from __future__ import annotations

from dataclasses import dataclass

from app.domain.observability.usage_models import (
    UsageEvent,
    UsageEventPhase,
    UsageOperation,
)

RATE_CARD_VERSION = "v2"
MICRO_CREDITS_PER_CREDIT = 1_000_000


# Base AI credits included per subscription billing period (1 credit = $0.001 USD raw API cost)
PLAN_DEFAULT_CREDITS: dict[str, int] = {
    "TRIAL": 500,
    "ESSENTIAL": 4_000,
    "ADVANCED": 10_000,
    "EXPERT": 25_000,
}


@dataclass(frozen=True)
class OperationRate:

    per_1k_input_units: int = 0
    per_1k_output_units: int = 0
    per_billed_unit: int = 0
    per_document_fallback: int = 0


# Versioned rate card v2 keyed by (provider, model, operation) — micro-credits (1 credit = 1,000,000 micro-credits = $0.001 USD)
_EXACT_RATES: dict[tuple[str, str, UsageOperation], OperationRate] = {
    # Generation / Router / Verifier / Judge
    ("openai", "gpt-6-luna", UsageOperation.GENERATE): OperationRate(
        per_1k_input_units=2_500_000, per_1k_output_units=10_000_000
    ),
    ("gemini", "gemini-3.5-flash-lite", UsageOperation.ROUTER): OperationRate(
        per_1k_input_units=500_000, per_1k_output_units=1_500_000
    ),
    ("gemini", "gemini-decision-1", UsageOperation.VERIFY_B): OperationRate(
        per_1k_input_units=500_000, per_1k_output_units=1_500_000
    ),
    ("gemini", "gemini-2.5-pro", UsageOperation.JUDGE): OperationRate(
        per_1k_input_units=2_000_000, per_1k_output_units=8_000_000
    ),
    # Embeddings
    ("gemini", "gemini-embedding-2", UsageOperation.QUERY_EMBEDDING): OperationRate(
        per_1k_input_units=100_000
    ),
    ("gemini", "gemini-embedding-2", UsageOperation.INDEX_EMBEDDING): OperationRate(
        per_1k_input_units=100_000
    ),
    # Rerank
    ("cohere", "rerank-v4.0-pro", UsageOperation.RERANK): OperationRate(
        per_billed_unit=2_000_000, per_document_fallback=200_000
    ),
}

# Fallback rates per operation when a new/unlisted model is configured
_DEFAULT_OPERATION_RATES: dict[UsageOperation, OperationRate] = {
    UsageOperation.ROUTER: OperationRate(per_1k_input_units=500_000, per_1k_output_units=1_500_000),
    UsageOperation.COVERAGE: OperationRate(per_1k_input_units=500_000, per_1k_output_units=1_500_000),
    UsageOperation.GENERATE: OperationRate(per_1k_input_units=1_500_000, per_1k_output_units=6_000_000),
    UsageOperation.VERIFY_B: OperationRate(per_1k_input_units=500_000, per_1k_output_units=1_500_000),
    UsageOperation.VERIFIED_CLAIM: OperationRate(per_1k_input_units=500_000, per_1k_output_units=1_500_000),
    UsageOperation.JUDGE: OperationRate(per_1k_input_units=2_000_000, per_1k_output_units=8_000_000),
    UsageOperation.TRANSLATE: OperationRate(per_1k_input_units=500_000, per_1k_output_units=1_500_000),
    UsageOperation.QUERY_EMBEDDING: OperationRate(per_1k_input_units=100_000),
    UsageOperation.INDEX_EMBEDDING: OperationRate(per_1k_input_units=100_000),
    UsageOperation.RERANK: OperationRate(per_billed_unit=2_000_000, per_document_fallback=200_000),
}


def resolve_rate(provider: str, model: str, operation: UsageOperation) -> OperationRate:
    key = (provider.lower().strip(), model.lower().strip(), operation)
    return _EXACT_RATES.get(key) or _DEFAULT_OPERATION_RATES[operation]


def compute_micro_credits(event: UsageEvent) -> tuple[str, int]:
    
    if event.event_phase is not UsageEventPhase.COMPLETED:
        return RATE_CARD_VERSION, 0

    rate = resolve_rate(event.provider, event.model, event.operation)
    if event.operation is UsageOperation.RERANK:
        if event.billed_units is not None:
            return RATE_CARD_VERSION, max(0, int(event.billed_units)) * rate.per_billed_unit
        docs = max(0, int(event.documents_sent or 0))
        return RATE_CARD_VERSION, docs * rate.per_document_fallback

    in_units = max(0, int(event.input_units or 0))
    out_units = max(0, int(event.output_units or 0))
    in_cost = (in_units * rate.per_1k_input_units) // 1000
    out_cost = (out_units * rate.per_1k_output_units) // 1000
    return RATE_CARD_VERSION, in_cost + out_cost


def credits_to_micro_credits(credits: int) -> int:
    return max(0, int(credits)) * MICRO_CREDITS_PER_CREDIT


def default_plan_credits(plan_code: str | None, subscription_status: str | None = None) -> int:
    if (subscription_status or "").strip().upper() == "TRIAL":
        return PLAN_DEFAULT_CREDITS["TRIAL"]
    normalized = (plan_code or "").strip().upper()
    return PLAN_DEFAULT_CREDITS.get(normalized, PLAN_DEFAULT_CREDITS["ESSENTIAL"])

