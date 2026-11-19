from __future__ import annotations

from uuid import UUID

from app.api.routers import knowledge_ai as main
from app.domain.pipeline.contracts import RetrievalOutput, RetrievedChunk


def test_retrieval_debug_endpoint_returns_chunk_metadata(monkeypatch):
    async def fake_retrieval_run(data):
        assert [value.value for value in data.visibility_allowed] == ["PUBLIC"]
        return RetrievalOutput(
            chunks=[
                RetrievedChunk(
                    chunk_id=UUID("11111111-1111-1111-1111-111111111111"),
                    document_id=UUID("22222222-2222-2222-2222-222222222222"),
                    content="Nội dung chunk mẫu để debug retrieval.",
                    rerank_score=0.987,
                    authority_level="OFFICIAL_POLICY",
                    effective_from="2026-01-01T00:00:00+00:00",
                    effective_to=None,
                )
            ],
            reformulate_count=0,
        )

    async def fake_list_contents(tenant_id):
        return [
            {
                "id": "content-1",
                "title": "Chính sách mẫu",
            }
        ]

    monkeypatch.setattr(main.retrieval, "run", fake_retrieval_run)
    monkeypatch.setattr(main.knowledge_gateway, "list_contents", fake_list_contents)
    monkeypatch.setattr(main, "content_document_id", lambda _content_id: UUID("22222222-2222-2222-2222-222222222222"))

    response = main.retrieval_debug_endpoint(
        main.RetrievalDebugRequest(query="debug query"),
        x_tenant_id="00000000-0000-0000-0000-000000000001",
    )


    import asyncio

    result = asyncio.run(response)
    payload = result.model_dump(by_alias=True, mode="json")
    assert result.query == "debug query"
    assert result.count == 1
    assert payload["chunks"][0]["title"] == "Chính sách mẫu"
    assert result.chunks[0].content_id == "content-1"
