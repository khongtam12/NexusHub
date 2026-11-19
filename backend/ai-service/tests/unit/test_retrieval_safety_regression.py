from datetime import datetime, timezone
from uuid import uuid4

import pytest

from app.application.pipeline.retrieval import _context_allowed
from app.application.pipeline import retrieval
from app.domain.pipeline.contracts import RetrievalInput
from app.infrastructure.cache import verified_answers
from app.domain.knowledge.access import KnowledgeScope


class FakeRedis:
    def __init__(self):
        self.values = {}

    async def get(self, name):
        return self.values.get(name)

    async def eval(self, script, numkeys, generation, name, epoch, *args):
        if self.values.get(generation, "0") != epoch:
            return None
        if args:
            self.values[name] = args[0]
            return True
        return self.values.get(name)

    async def incr(self, name):
        self.values[name] = str(int(self.values.get(name, 0)) + 1)


@pytest.mark.asyncio
async def test_stale_answer_cannot_be_written_to_new_epoch():
    client = FakeRedis()
    tenant, bot = uuid4(), uuid4()
    epoch = await verified_answers.current_epoch(tenant, client=client)
    await verified_answers.invalidate_tenant(tenant, client=client)
    answer = verified_answers.CachedAnswer('old answer', (), ())
    options = dict(scope=KnowledgeScope.CUSTOMER_FIN, epoch=epoch, client=client)
    assert not await verified_answers.put(tenant, bot, 'question', answer, **options)
    assert await verified_answers.get(tenant, bot, 'question', **options) is None


def test_neighbour_must_match_retrieval_scope():
    tenant, owner, doc = uuid4(), uuid4(), uuid4()
    data = RetrievalInput(query='q', tenant_id=tenant, owner_id=owner,
                          now_ts=datetime(2026, 1, 1, tzinfo=timezone.utc), max_reformulate=1)
    item = {'tenant_id': str(tenant), 'owner_id': str(owner), 'document_id': str(doc),
            'visibility': 'PUBLIC', 'fin_enabled': True, 'embedding_profile_id': 'profile',
            'index_version': 'v2'}
    versions = {str(doc): 'v2'}
    assert _context_allowed(item, data, 'profile', versions)
    for change in ({'index_version': 'v1'}, {'visibility': 'INTERNAL'},
                   {'tenant_id': str(uuid4())}, {'owner_id': str(uuid4())},
                   {'fin_enabled': False}, {'embedding_profile_id': 'other'},
                   {'effective_to': '2025-12-31T00:00:00Z'}):
        assert not _context_allowed({**item, **change}, data, 'profile', versions)


@pytest.mark.asyncio
async def test_fin_cannot_request_internal_even_if_caller_asks(monkeypatch):
    monkeypatch.setattr(retrieval, "get_pipeline_dependencies", lambda: pytest.fail("must not search"))
    result = await retrieval.run(RetrievalInput(
        query="staff procedure", tenant_id=uuid4(), now_ts=datetime.now(timezone.utc),
        max_reformulate=0, visibility_allowed=["INTERNAL"],
    ))
    assert result.chunks == []


@pytest.mark.asyncio
async def test_empty_retrieval_searches_original_and_rewrite_once_without_rerank(monkeypatch):
    from types import SimpleNamespace

    embedded = []
    lexical_queries = []
    vector_calls = []

    async def embed(query, task):
        embedded.append(query)
        return [1.0]

    async def vector_search(collection, vector, **kwargs):
        vector_calls.append(kwargs)
        return []

    async def lexical_search(index, query, **kwargs):
        lexical_queries.append(query)
        return []

    async def unexpected_rerank(*args):
        pytest.fail("reranker must not run without candidates")

    dependencies = SimpleNamespace(
        knowledge_generations=None, embedding_profile_id="profile",
        llm=SimpleNamespace(embed_text=embed, score_pairs=unexpected_rerank),
        vector_search=SimpleNamespace(search=vector_search),
        lexical_search=SimpleNamespace(search=lexical_search),
    )
    monkeypatch.setattr(retrieval, "get_pipeline_dependencies", lambda: dependencies)
    data = RetrievalInput(query="hoan tien", tenant_id=uuid4(),
                          now_ts=datetime.now(timezone.utc), max_reformulate=1)
    result = await retrieval.run(data)
    assert embedded == ["hoan tien", "hoàn tiền"]
    assert lexical_queries == embedded
    assert len(vector_calls) == 2
    assert result.chunks == []
    assert result.reformulate_count == 1
