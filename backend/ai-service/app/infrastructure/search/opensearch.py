
from __future__ import annotations

from typing import Any

from opensearchpy import AsyncOpenSearch, helpers
from underthesea import word_tokenize

from app.config.settings import settings
from app.domain.channels import KnowledgeAudience

client = AsyncOpenSearch(hosts=[settings.opensearch_url])


async def close() -> None:
    await client.close()

_INDEX_BODY = {
    "settings": {"analysis": {"analyzer": {"vi_pretokenized": {"type": "whitespace"}}}},
    "mappings": {
        "properties": {
            "content": {"type": "text", "index": False},
            "content_tokenized": {"type": "text", "analyzer": "vi_pretokenized"},
            "title": {"type": "text", "index": False},
            "external_ref": {"type": "keyword", "index": False},
            "tenant_id": {"type": "keyword"},
            "visibility": {"type": "keyword"},
            "owner_id": {"type": "keyword"},
            "document_id": {"type": "keyword"},
            "chunk_index": {"type": "integer"},
            "section_path": {"type": "keyword"},
            "section_title": {"type": "keyword"},
            "previous_chunk_id": {"type": "keyword"},
            "next_chunk_id": {"type": "keyword"},
            "content_hash": {"type": "keyword"},
            "raw_content_hash": {"type": "keyword"},
            "normalized_content_hash": {"type": "keyword"},
            "source_version": {"type": "keyword"},
            "parser_version": {"type": "keyword"},
            "quality_flags": {"type": "keyword"},
            "index_version": {"type": "keyword"},
            "is_active": {"type": "boolean"},
            "source_image_count": {"type": "integer"},
            "effective_from": {"type": "date"},
            "effective_to": {"type": "date"},
            "authority_level": {"type": "keyword"},
            "embedding_profile_id": {"type": "keyword"},
            "fin_enabled": {"type": "boolean"},
            "copilot_enabled": {"type": "boolean"},
        }
    },
}


def tokenize(text: str) -> str:
    return word_tokenize(text, format="text")


async def ensure_index(index: str) -> None:
    if not await client.indices.exists(index=index):
        await client.indices.create(index=index, body=_INDEX_BODY)


async def index_chunk(index: str, chunk_id: str, payload: dict[str, Any]) -> None:
    body = {**payload, "content_tokenized": tokenize(payload["content"])}
    await client.index(index=index, id=chunk_id, body=body, refresh=True)


async def bulk_index_chunks(index: str, payloads: dict[str, dict[str, Any]]) -> None:
    actions = (
        {
            "_op_type": "index",
            "_index": index,
            "_id": chunk_id,
            "_source": {**payload, "content_tokenized": tokenize(payload["content"])},
        }
        for chunk_id, payload in payloads.items()
    )
    await helpers.async_bulk(client, actions, refresh=True)


async def delete_by_document(index: str, document_id: str) -> None:
    await client.delete_by_query(
        index=index, body={"query": {"term": {"document_id": document_id}}}, refresh=True
    )


def _document_version_query(document_id: str, index_version: str) -> dict:
    return {
        "bool": {
            "filter": [
                {"term": {"document_id": document_id}},
                {"term": {"index_version": index_version}},
            ]
        }
    }


async def count_by_document_version(index: str, document_id: str, index_version: str) -> int:
    response = await client.count(index=index, body={"query": _document_version_query(document_id, index_version)})
    return int(response["count"])


async def set_version_active(index: str, document_id: str, index_version: str, active: bool) -> None:
    await client.update_by_query(
        index=index,
        body={
            "script": {"source": "ctx._source.is_active = params.active", "params": {"active": active}},
            "query": _document_version_query(document_id, index_version),
        },
        conflicts="proceed",
        refresh=True,
    )


async def set_other_versions_inactive(index: str, document_id: str, active_version: str) -> None:
    await client.update_by_query(
        index=index,
        body={
            "script": {"source": "ctx._source.is_active = false"},
            "query": {
                "bool": {
                    "filter": [{"term": {"document_id": document_id}}],
                    "must_not": [{"term": {"index_version": active_version}}],
                }
            },
        },
        conflicts="proceed",
        refresh=True,
    )


async def set_all_versions_inactive(index: str, document_id: str) -> None:
    await client.update_by_query(
        index=index,
        body={
            "script": {"source": "ctx._source.is_active = false"},
            "query": {"term": {"document_id": document_id}},
        },
        conflicts="proceed",
        refresh=True,
    )


async def list_active_document_versions(index: str, tenant_id: str) -> dict[str, str]:
    response = await client.search(
        index=index,
        body={
            "query": {
                "bool": {
                    "filter": [
                        {"term": {"tenant_id": tenant_id}},
                        {
                            "bool": {
                                "should": [
                                    {"term": {"is_active": True}},
                                    {"bool": {"must_not": {"exists": {"field": "is_active"}}}},
                                ],
                                "minimum_should_match": 1,
                            }
                        },
                        {"exists": {"field": "index_version"}},
                    ]
                }
            },
            "size": 0,
            "aggs": {
                "by_document": {
                    "terms": {"field": "document_id", "size": 10000},
                    "aggs": {
                        "version": {
                            "top_hits": {
                                "size": 1,
                                "_source": ["index_version"],
                            }
                        }
                    },
                }
            },
        },
    )
    return {
        str(bucket["key"]): str(bucket["version"]["hits"]["hits"][0]["_source"]["index_version"])
        for bucket in response["aggregations"]["by_document"]["buckets"]
        if bucket["version"]["hits"]["hits"]
    }


async def list_active_source_snapshots(index: str, tenant_id: str) -> dict[str, dict]:
    """Reconstruct source-level metadata when adopting a legacy active index."""
    response = await client.search(
        index=index,
        body={
            "query": {
                "bool": {
                    "filter": [
                        {"term": {"tenant_id": tenant_id}},
                        {
                            "bool": {
                                "should": [
                                    {"term": {"is_active": True}},
                                    {"bool": {"must_not": {"exists": {"field": "is_active"}}}},
                                ],
                                "minimum_should_match": 1,
                            }
                        },
                        {"exists": {"field": "index_version"}},
                    ]
                }
            },
            "size": 0,
            "aggs": {
                "by_document": {
                    "terms": {"field": "document_id", "size": 10000},
                    "aggs": {
                        "source": {
                            "top_hits": {
                                "size": 1,
                                "_source": [
                                    "index_version",
                                    "source_content_id",
                                    "source_type",
                                    "source_version",
                                    "title",
                                ],
                            }
                        }
                    },
                }
            },
        },
    )
    snapshots: dict[str, dict] = {}
    for bucket in response["aggregations"]["by_document"]["buckets"]:
        hits = bucket["source"]["hits"]["hits"]
        if not hits:
            continue
        source = hits[0]["_source"]
        document_id = str(bucket["key"])
        snapshots[document_id] = {
            "document_id": document_id,
            "source_content_id": source.get("source_content_id"),
            "title": source.get("title") or "Knowledge source",
            "source_type": source.get("source_type"),
            "source_version": source.get("source_version"),
            "index_version": str(source["index_version"]),
            "searchable_section_count": int(bucket.get("doc_count", 0)),
        }
    return snapshots


async def delete_inactive_by_document(index: str, document_id: str) -> None:
    await client.delete_by_query(
        index=index,
        body={
            "query": {
                "bool": {
                    "filter": [
                        {"term": {"document_id": document_id}},
                        {"term": {"is_active": False}},
                    ]
                }
            }
        },
        refresh=True,
    )


def _visibility_filter(
    tenant_id: str,
    visibility_allowed: list[str],
    now_ts: str,
    owner_id: str | None,
    audience: KnowledgeAudience | None,
    document_versions: dict[str, str] | None,
) -> list[dict]:
    filters: list[dict] = [
        {"term": {"tenant_id": tenant_id}},
        {"terms": {"visibility": visibility_allowed}},
        {
            "bool": {
                "should": [
                    {"bool": {"must_not": {"exists": {"field": "effective_to"}}}},
                    {"range": {"effective_to": {"gte": now_ts}}},
                ],
                "minimum_should_match": 1,
            }
        },
        {
            "bool": {
                "should": [
                    {"bool": {"must_not": {"exists": {"field": "effective_from"}}}},
                    {"range": {"effective_from": {"lte": now_ts}}},
                ],
                "minimum_should_match": 1,
            }
        },
    ]
    if document_versions is None:
        filters.append({
            "bool": {
                "should": [
                    {"term": {"is_active": True}},
                    {"bool": {"must_not": {"exists": {"field": "is_active"}}}},
                ],
                "minimum_should_match": 1,
            }
        })
    else:
        filters.append({
            "bool": {
                "should": [
                    {"bool": {"filter": [
                        {"term": {"document_id": document_id}},
                        {"term": {"index_version": index_version}},
                    ]}}
                    for document_id, index_version in document_versions.items()
                ],
                "minimum_should_match": 1,
            }
        })
    if owner_id is not None:
        filters.append({"term": {"owner_id": owner_id}})
    if audience is not None:
        filters.append({"term": {f"{audience.value}_enabled": True}})
    return filters


async def search(
    index: str,
    query: str,
    tenant_id: str,
    visibility_allowed: list[str],
    now_ts: str,
    owner_id: str | None = None,
    limit: int = 10,
    audience: KnowledgeAudience | None = None,
    document_versions: dict[str, str] | None = None,
) -> list[dict]:
    if document_versions == {}:
        return []
    body = {
        "query": {
            "bool": {
                "must": {"match": {"content_tokenized": tokenize(query)}},
                "filter": _visibility_filter(
                    tenant_id, visibility_allowed, now_ts, owner_id, audience, document_versions
                ),
            }
        },
        "size": limit,
    }
    response = await client.search(index=index, body=body)
    return [
        {
            "id": hit["_id"],
            "score": hit["_score"],
            **{k: v for k, v in hit["_source"].items() if k != "content_tokenized"},
        }
        for hit in response["hits"]["hits"]
    ]
