from __future__ import annotations

import json
from types import SimpleNamespace
from uuid import uuid4

import pytest

from app.application.conversations import info_task_processor
from app.domain.knowledge.access import KnowledgeScope
from app.domain.pipeline.contracts import PolicyAction, PolicyCheckOutput, RoutedTask, Track
from app.infrastructure.cache import verified_answers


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


async def test_cached_citation_keeps_document_id_and_old_entries_still_load():
    client = FakeRedis()
    tenant, bot = uuid4(), uuid4()
    options = dict(scope=KnowledgeScope.CUSTOMER_FIN, epoch="0", client=client)
    document_id = str(uuid4())
    answer = verified_answers.CachedAnswer(
        "answer", (verified_answers.CachedCitation(chunk_id=str(uuid4()), document_id=document_id),), (document_id,)
    )

    assert await verified_answers.put(tenant, bot, "question", answer, **options)
    assert (await verified_answers.get(tenant, bot, "question", **options)).citations[0].document_id == document_id

    key = next(k for k in client.values if k != verified_answers._epoch_key(tenant))
    client.values[key] = json.dumps({
        "schema_version": 3, "text": "old", "citations": [{"chunk_id": str(uuid4()), "effective_to": None}],
        "source_document_ids": [],
    })
    old = await verified_answers.get(tenant, bot, "question", **options)
    assert old is not None and old.citations[0].document_id is None


@pytest.fixture
def cache_hit(monkeypatch):
    recorded = []
    document_id = uuid4()
    cached = verified_answers.CachedAnswer(
        "Refunds take 5 days.",
        (
            verified_answers.CachedCitation(chunk_id=str(uuid4()), document_id=str(document_id)),
            verified_answers.CachedCitation(chunk_id=str(uuid4())),
        ),
        (str(document_id),),
    )

    async def traced(fn, **kwargs):
        return await fn()

    async def allow(data):
        return PolicyCheckOutput(action=PolicyAction.ALLOW)

    async def current_epoch(tenant_id):
        return "0"

    async def get(*args, **kwargs):
        return cached

    async def record_citation(record):
        recorded.append(record)

    monkeypatch.setattr(info_task_processor, "_traced", traced)
    monkeypatch.setattr(info_task_processor.policy, "check_pre", allow)
    monkeypatch.setattr(info_task_processor.policy, "check_post", allow)
    monkeypatch.setattr(info_task_processor.settings, "verified_answer_cache_enabled", True)
    monkeypatch.setattr(info_task_processor.settings, "policy_semantic_shadow_enabled", False)
    monkeypatch.setattr(info_task_processor.verified_answers, "current_epoch", current_epoch)
    monkeypatch.setattr(info_task_processor.verified_answers, "get", get)
    monkeypatch.setattr(info_task_processor.analytics_store, "record_citation", record_citation)
    return SimpleNamespace(recorded=recorded, document_id=document_id)


async def _run(turn_id, task_id, tenant_id):
    task = RoutedTask(id="t1", task=None, query="how long do refunds take", track=Track.INFO, tier=None,
                      params=None, depends_on=[], confidence=0.9)
    bot = SimpleNamespace(id=uuid4(), runtime_limits=None, policy_rules=[])
    return await info_task_processor.process_info_task(task, task_id, "how long do refunds take", turn_id, bot, tenant_id)


async def test_cache_hit_records_citations_for_the_current_turn(cache_hit):
    turn_id, task_id, tenant_id = uuid4(), uuid4(), uuid4()

    outcome = await _run(turn_id, task_id, tenant_id)

    assert outcome.reason == "verified_answer_cache_hit"
    assert len(cache_hit.recorded) == 1
    record = cache_hit.recorded[0]
    assert (record.turn_id, record.task_id, record.tenant_id) == (turn_id, task_id, tenant_id)
    assert record.document_id == cache_hit.document_id
    assert (record.task_status, record.verifier_verdict, record.source) == ("DONE", "SUPPORTED", "FIN")


async def test_cache_hit_still_answers_when_recording_fails(cache_hit, monkeypatch):
    async def failing(record):
        raise RuntimeError("mongo down")

    monkeypatch.setattr(info_task_processor.analytics_store, "record_citation", failing)

    outcome = await _run(uuid4(), uuid4(), uuid4())

    assert outcome.reason == "verified_answer_cache_hit"
    assert outcome.result.result_or_hedge == "Refunds take 5 days."
