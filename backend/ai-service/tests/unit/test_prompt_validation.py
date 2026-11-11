from __future__ import annotations

from app.application import prompt_validation


def test_prompt_validation_accepts_guidance_inside_runtime_budget(monkeypatch):
    monkeypatch.setattr(prompt_validation.settings, "generator_business_prompt_max_tokens", 50)

    result = prompt_validation.validate_prompt(
        "Friendly and concise",
        "Answer from approved knowledge. Ask a teammate when evidence is missing.",
    )

    assert result["valid"] is True
    assert result["will_truncate"] is False
    assert result["estimated_tokens"] <= result["max_business_tokens"]


def test_prompt_validation_blocks_content_that_runtime_would_truncate(monkeypatch):
    monkeypatch.setattr(prompt_validation.settings, "generator_business_prompt_max_tokens", 8)

    result = prompt_validation.validate_prompt(
        "Friendly support assistant",
        "Always explain the answer clearly and include every relevant approved detail.",
    )

    assert result["valid"] is False
    assert result["will_truncate"] is True
    assert any(issue["code"] == "BUSINESS_PROMPT_TRUNCATED" for issue in result["issues"])


def test_prompt_validation_blocks_unimplemented_dynamic_fields(monkeypatch):
    monkeypatch.setattr(prompt_validation.settings, "generator_business_prompt_max_tokens", 100)

    result = prompt_validation.validate_prompt(
        "Friendly",
        "Greet the customer as {{customer_name}}.",
    )

    assert result["valid"] is False
    assert any(issue["code"] == "UNSUPPORTED_DYNAMIC_VARIABLE" for issue in result["issues"])
