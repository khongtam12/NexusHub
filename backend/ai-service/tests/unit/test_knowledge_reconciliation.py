from datetime import datetime, timezone
from uuid import uuid4

from app.application.knowledge import reconciliation
from app.application.knowledge.indexer import content_document_id
from app.domain.knowledge.generations import (
    KnowledgeGenerationStatus,
    KnowledgeIndexGeneration,
    KnowledgeSourceSnapshot,
)


def _content(content_id: str, version: str = "v2") -> dict:
    return {
        "id": content_id,
        "title": f"Source {content_id}",
        "status": "PUBLISHED",
        "finEnabled": True,
        "copilotEnabled": False,
        "updatedAt": version,
    }


def _generation(
    document_versions: dict[str, str],
    source_snapshots: dict[str, KnowledgeSourceSnapshot],
) -> KnowledgeIndexGeneration:
    return KnowledgeIndexGeneration(
        id=uuid4(),
        tenant_id=uuid4(),
        embedding_profile_id="embedding-v1",
        vector_collection="kb_chunks",
        search_index="kb_chunks",
        document_versions=document_versions,
        source_snapshots=source_snapshots,
        status=KnowledgeGenerationStatus.ACTIVE,
        created_by="test",
        created_at=datetime.now(timezone.utc),
        activated_at=datetime.now(timezone.utc),
    )


def test_legacy_document_is_metadata_backfill_not_missing():
    content_id = "content-1"
    document_id = content_document_id(content_id)
    generation = _generation(
        {str(document_id): "index-v1"},
        {
            str(document_id): KnowledgeSourceSnapshot(
                document_id=document_id,
                source_content_id=None,
                source_version=None,
                title="Legacy source",
                index_version="index-v1",
            )
        },
    )

    result = reconciliation.inspect_sources([_content(content_id)], generation)

    assert result.missing_source_ids == []
    assert result.metadata_backfill_source_ids == [content_id]
    assert result.ready is False


def test_inspection_distinguishes_missing_stale_ready_and_unexpected_sources():
    ready_id, stale_id, missing_id = "ready", "stale", "missing"
    ready_document = content_document_id(ready_id)
    stale_document = content_document_id(stale_id)
    unexpected_document = uuid4()
    generation = _generation(
        {
            str(ready_document): "ready-index",
            str(stale_document): "stale-index",
            str(unexpected_document): "unexpected-index",
        },
        {
            str(ready_document): KnowledgeSourceSnapshot(
                document_id=ready_document,
                source_content_id=ready_id,
                source_version="v2",
                title="Ready",
                index_version="ready-index",
            ),
            str(stale_document): KnowledgeSourceSnapshot(
                document_id=stale_document,
                source_content_id=stale_id,
                source_version="v1",
                title="Stale",
                index_version="stale-index",
            ),
        },
    )

    result = reconciliation.inspect_sources(
        [_content(ready_id), _content(stale_id), _content(missing_id)],
        generation,
    )

    assert result.ready_source_ids == [ready_id]
    assert result.stale_source_ids == [stale_id]
    assert result.missing_source_ids == [missing_id]
    assert result.unexpected_document_ids == [str(unexpected_document)]
    assert result.ready is False


def test_unpublished_and_disabled_contents_are_not_expected():
    contents = [
        {**_content("draft"), "status": "DRAFT"},
        {**_content("disabled"), "finEnabled": False, "copilotEnabled": False},
        _content("published"),
    ]

    result = reconciliation.expected_sources(contents)

    assert list(result) == ["published"]


def test_duplicate_published_titles_block_readiness():
    contents = [
        {**_content("first"), "title": "Design Pattern"},
        {**_content("second"), "title": "  design   pattern  "},
    ]

    result = reconciliation.inspect_sources(contents, None)

    assert result.duplicate_source_groups == [["first", "second"]]
    assert result.ready is False
