"""Integration test for verify_b (build-plan-v0.1.md task 3.6).

Needs OPENAI_API_KEY. Costs a real API call each run.
"""

from app.application.pipeline.verification import verify_b
from app.domain.evaluation.models import VerifierVerdict
from app.domain.pipeline.contracts import VerifyBInput

_SOURCE = "Gói Pro: 490.000đ/tháng (tính theo mỗi workspace). Tối đa 10 người dùng."


async def test_supported_claim():
    result = await verify_b(VerifyBInput(claim="Gói Pro giá 490.000đ/tháng.", source_text=_SOURCE))

    assert result.verdict is VerifierVerdict.SUPPORTED
    assert result.reason


async def test_conflicting_claim_with_wrong_number():
    result = await verify_b(VerifyBInput(claim="Gói Pro giá 590.000đ/tháng.", source_text=_SOURCE))

    assert result.verdict is VerifierVerdict.CONFLICTING


async def test_unsupported_claim_not_in_source():
    result = await verify_b(
        VerifyBInput(claim="Gói Pro hỗ trợ webhook không giới hạn.", source_text=_SOURCE)
    )

    assert result.verdict is VerifierVerdict.UNSUPPORTED
