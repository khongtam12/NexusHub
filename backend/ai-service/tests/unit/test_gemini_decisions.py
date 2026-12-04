import asyncio
import json
from types import SimpleNamespace
from unittest.mock import AsyncMock

import httpx
import pytest

from app.infrastructure.llm import gateway
from app.infrastructure.llm.providers import gemini_decisions


def _response(choice="SUPPORTED", confidence=0.95):
    return {
        "answers": {"claim_support": {"type": "choice", "choice": choice, "confidence": confidence}},
        "usage": {"total_input_tokens": 24, "total_output_tokens": 2},
    }


@pytest.fixture
def verifier(monkeypatch):
    settings = SimpleNamespace(
        verify_b_gemini_decisions_enabled=True,
        verify_b_gemini_decisions_min_confidence=0.90,
        gemini_api_key="test-key",
    )
    fallback = AsyncMock(return_value='{"verdict":"UNSUPPORTED","reason":"fallback"}')
    monkeypatch.setattr(gateway, "settings", settings)
    monkeypatch.setattr(gateway, "_structured_call_with_fallback", fallback)
    return settings, fallback


@pytest.mark.parametrize("verdict", ["SUPPORTED", "CONFLICTING", "UNSUPPORTED"])
async def test_high_confidence_verdict_uses_decisions_and_records_model(monkeypatch, verifier, verdict):
    _, fallback = verifier

    def handler(request):
        assert request.method == "POST"
        assert str(request.url) == "https://generativelanguage.googleapis.com/v1beta/decisions"
        assert request.headers["x-goog-api-key"] == "test-key"
        payload = json.loads(request.content)
        assert payload["model"] == "gemini-decision-1"
        assert json.loads(payload["input"]) == {"claim": "Gói Scale", "source_text": "| Scale | 61 |"}
        assert set(payload["questions"]["claim_support"]["criteria"]) == {
            "SUPPORTED", "CONFLICTING", "UNSUPPORTED",
        }
        return httpx.Response(200, json=_response(verdict, 0.90))

    async with httpx.AsyncClient(transport=httpx.MockTransport(handler)) as client:
        monkeypatch.setattr(gemini_decisions, "client", client)
        result = json.loads(await gateway.verify_claim("Gói Scale", "| Scale | 61 |"))

    assert result["verdict"] == verdict
    assert result["reason"]
    call = gateway._LAST_CALL.get()
    assert (call.role, call.model) == (gateway.Role.VERIFIER, "gemini-decision-1")
    assert (call.input_tokens, call.output_tokens) == (24, 2)
    fallback.assert_not_awaited()


@pytest.mark.parametrize("status,body", [
    (200, _response(confidence=0.89)), (200, _response(confidence=True)),
    (200, _response(choice="UNKNOWN")), (200, {"answers": {}}), (200, None),
    (403, {}), (429, {}), (503, {}), (302, {}),
])
async def test_invalid_or_unavailable_decisions_uses_standard_verifier(monkeypatch, verifier, status, body):
    _, fallback = verifier

    def handler(_):
        if body is None:
            return httpx.Response(status, content=b"not JSON")
        return httpx.Response(status, json=body, headers={"Location": "https://example.org/"})

    async with httpx.AsyncClient(transport=httpx.MockTransport(handler)) as client:
        monkeypatch.setattr(gemini_decisions, "client", client)
        assert await gateway.verify_claim("claim", "source") == fallback.return_value

    fallback.assert_awaited_once()
    assert fallback.await_args.args[0] == gateway.Role.VERIFIER


@pytest.mark.parametrize("enabled,key", [(False, "test-key"), (True, " ")])
async def test_disabled_or_missing_key_does_not_call_decisions(monkeypatch, verifier, enabled, key):
    settings, fallback = verifier
    settings.verify_b_gemini_decisions_enabled = enabled
    settings.gemini_api_key = key
    classify = AsyncMock()
    monkeypatch.setattr(gemini_decisions, "classify_claim", classify)
    assert await gateway.verify_claim("claim", "source") == fallback.return_value
    classify.assert_not_awaited()


async def test_total_deadline_falls_back(monkeypatch, verifier):
    _, fallback = verifier

    async def handler(_):
        await asyncio.Event().wait()

    monkeypatch.setattr(gemini_decisions, "TIMEOUT_SECONDS", 0.01)
    async with httpx.AsyncClient(transport=httpx.MockTransport(handler)) as client:
        monkeypatch.setattr(gemini_decisions, "client", client)
        assert await gateway.verify_claim("claim", "source") == fallback.return_value
    fallback.assert_awaited_once()
