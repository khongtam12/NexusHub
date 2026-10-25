from datetime import datetime, timezone
from uuid import uuid4

import pytest
from fastapi import HTTPException

from app.api.routers.knowledge_generations import _decode_cursor, _encode_cursor, _response
from app.api.contracts.knowledge_generations import KnowledgeIndexGenerationResponse
from app.domain.knowledge.generations import KnowledgeGenerationStatus, KnowledgeIndexGeneration


def _generation() -> KnowledgeIndexGeneration:
    return KnowledgeIndexGeneration(
        id=uuid4(),
        tenant_id=uuid4(),
        embedding_profile_id="embedding-v1",
        vector_collection="vectors",
        search_index="search",
        document_versions={},
        status=KnowledgeGenerationStatus.ACTIVE,
        created_by="test",
        created_at=datetime(2026, 10, 25, 8, 30, tzinfo=timezone.utc),
    )


def test_generation_cursor_round_trip_preserves_mongo_sort_values():
    generation = _generation()

    created_at, generation_id = _decode_cursor(_encode_cursor(generation))

    assert created_at == generation.model_dump(mode="json")["created_at"]
    assert generation_id == generation.id


def test_generation_cursor_rejects_malformed_value():
    with pytest.raises(HTTPException) as exc_info:
        _decode_cursor("not-a-valid-cursor")

    assert exc_info.value.status_code == 400


def test_domain_generation_is_mapped_to_public_response_contract():
    generation = _generation()

    response = _response(generation)

    assert isinstance(response, KnowledgeIndexGenerationResponse)
    assert response.id == generation.id
    assert response.tenant_id == generation.tenant_id
    assert response.model_dump(by_alias=True)["createdAt"] == generation.created_at
