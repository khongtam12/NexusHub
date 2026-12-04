"""Mongo registry for immutable tenant knowledge generations and active pointers."""

from __future__ import annotations

from datetime import datetime, timezone
from uuid import UUID, uuid4

from pymongo import ASCENDING, DESCENDING, AsyncMongoClient

from app.config.settings import settings
from app.domain.knowledge.generations import (
    KnowledgeGenerationChange,
    KnowledgeGenerationStatus,
    KnowledgeIndexGeneration,
    KnowledgeSourceSnapshot,
)

_client = AsyncMongoClient(settings.mongo_uri_trace)
_database = _client.get_default_database()
_generations = _database.get_collection("knowledge_index_generations")
_active_pointers = _database.get_collection("active_knowledge_indexes")
_activation_audit = _database.get_collection("knowledge_generation_activation_audit")

def _now() -> datetime:
    return datetime.now(timezone.utc)


def _model(document: dict) -> KnowledgeIndexGeneration:
    value = dict(document)
    value.pop("_id", None)
    return KnowledgeIndexGeneration.model_validate(value)


async def ensure_indexes() -> None:
    await _generations.create_index(
        [
            ("tenant_id", ASCENDING),
            ("embedding_profile_id", ASCENDING),
            ("created_at", DESCENDING),
            ("id", DESCENDING),
        ]
    )
    await _active_pointers.create_index(
        [("tenant_id", ASCENDING), ("embedding_profile_id", ASCENDING)], unique=True
    )
    await _active_pointers.create_index(
        [("tenant_id", ASCENDING), ("updated_at", DESCENDING)]
    )
    await _activation_audit.create_index(
        [("tenant_id", ASCENDING), ("created_at", DESCENDING)]
    )


async def close() -> None:
    await _client.close()


async def list_generations(
    tenant_id: UUID, embedding_profile_id: str, limit: int = 50
) -> list[KnowledgeIndexGeneration]:
    cursor = _generations.find(
        {"tenant_id": str(tenant_id), "embedding_profile_id": embedding_profile_id}
    ).sort("created_at", DESCENDING).limit(limit)
    return [_model(document) async for document in cursor]


async def list_generation_page(
    tenant_id: UUID,
    embedding_profile_id: str,
    limit: int = 25,
    *,
    before_created_at: str | None = None,
    before_id: UUID | None = None,
) -> tuple[list[KnowledgeIndexGeneration], bool]:
    query: dict = {
        "tenant_id": str(tenant_id),
        "embedding_profile_id": embedding_profile_id,
    }
    if before_created_at is not None and before_id is not None:
        query["$or"] = [
            {"created_at": {"$lt": before_created_at}},
            {"created_at": before_created_at, "id": {"$lt": str(before_id)}},
        ]

    cursor = (
        _generations.find(query)
        .sort([("created_at", DESCENDING), ("id", DESCENDING)])
        .limit(limit + 1)
    )
    documents = [document async for document in cursor]
    return [_model(document) for document in documents[:limit]], len(documents) > limit


async def get_generation(
    tenant_id: UUID, embedding_profile_id: str, generation_id: UUID
) -> KnowledgeIndexGeneration | None:
    document = await _generations.find_one({
        "id": str(generation_id),
        "tenant_id": str(tenant_id),
        "embedding_profile_id": embedding_profile_id,
    })
    return _model(document) if document else None


async def get_active(
    tenant_id: UUID,
    embedding_profile_id: str,
    *,
    fallback_any_profile: bool = False,
) -> KnowledgeIndexGeneration | None:
    # Activation and rollback can be performed by another process.
    pointer = await _active_pointers.find_one({
        "tenant_id": str(tenant_id),
        "embedding_profile_id": embedding_profile_id,
    })
    if pointer:
        return await get_generation(tenant_id, embedding_profile_id, UUID(pointer["generation_id"]))
    if fallback_any_profile:
        fallback = await _active_pointers.find_one(
            {"tenant_id": str(tenant_id)},
            sort=[("updated_at", DESCENDING)],
        )
        if fallback:
            return await get_generation(
                tenant_id,
                str(fallback["embedding_profile_id"]),
                UUID(fallback["generation_id"]),
            )

    return None


async def get_active_for_tenant(
    tenant_id: UUID,
    preferred_embedding_profile_id: str,
) -> KnowledgeIndexGeneration | None:
    """Dual-read helper: prefer the current embedding profile, falling back to the latest active profile."""
    return await get_active(
        tenant_id,
        preferred_embedding_profile_id,
        fallback_any_profile=True,
    )


async def create_validated(
    *,
    tenant_id: UUID,
    embedding_profile_id: str,
    vector_collection: str,
    search_index: str,
    document_versions: dict[str, str],
    source_snapshots: dict[str, KnowledgeSourceSnapshot],
    changes: list[KnowledgeGenerationChange],
    previous_generation_id: UUID | None,
    actor: str,
    reason: str | None,
) -> KnowledgeIndexGeneration:
    generation = KnowledgeIndexGeneration(
        id=uuid4(),
        tenant_id=tenant_id,
        embedding_profile_id=embedding_profile_id,
        vector_collection=vector_collection,
        search_index=search_index,
        document_versions=dict(sorted(document_versions.items())),
        source_snapshots=dict(sorted(source_snapshots.items())),
        changes=changes,
        status=KnowledgeGenerationStatus.VALIDATED,
        previous_generation_id=previous_generation_id,
        created_by=actor,
        created_at=_now(),
        reason=reason,
    )
    await _generations.insert_one(generation.model_dump(mode="json"))
    return generation


async def activate(
    tenant_id: UUID,
    embedding_profile_id: str,
    generation_id: UUID,
    actor: str,
    reason: str | None,
) -> KnowledgeIndexGeneration | None:
    generation = await get_generation(tenant_id, embedding_profile_id, generation_id)
    if generation is None or generation.status is KnowledgeGenerationStatus.FAILED:
        return None

    now = _now()
    pointer_filter = {
        "tenant_id": str(tenant_id),
        "embedding_profile_id": embedding_profile_id,
    }
    current_pointer = await _active_pointers.find_one(pointer_filter)
    current_id = current_pointer.get("generation_id") if current_pointer else None

    # The pointer replacement is the retrieval cut-over. Generation documents remain
    # available so a retired snapshot can be activated again without re-indexing.
    await _active_pointers.replace_one(
        pointer_filter,
        {
            **pointer_filter,
            "generation_id": str(generation_id),
            "updated_by": actor,
            "updated_at": now,
            "reason": reason,
        },
        upsert=True,
    )
    await _activation_audit.insert_one({
        "id": str(uuid4()),
        "tenant_id": str(tenant_id),
        "embedding_profile_id": embedding_profile_id,
        "previous_generation_id": current_id,
        "generation_id": str(generation_id),
        "actor": actor,
        "reason": reason,
        "created_at": now,
    })
    if current_id and current_id != str(generation_id):
        await _generations.update_one(
            {"id": current_id},
            {"$set": {"status": KnowledgeGenerationStatus.RETIRED.value}},
        )
    await _generations.update_one(
        {"id": str(generation_id)},
        {"$set": {
            "status": KnowledgeGenerationStatus.ACTIVE.value,
            "activated_by": actor,
            "activated_at": now,
            "reason": reason or generation.reason,
        }},
    )
    return await get_generation(tenant_id, embedding_profile_id, generation_id)
