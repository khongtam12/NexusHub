from datetime import datetime, timezone
from uuid import uuid4

from app.domain.channels import ChannelType
from app.domain.deployment import DeploymentMode
from app.domain.conversation.models import CoverageStatus, Turn, TurnStatus, UncoveredSpan
from app.domain.policy import PolicyRuleAction, PolicyStage
from app.infrastructure.persistence.bot_version_store import default_bot_version_id
from app.domain.pipeline.contracts import Coverage, GuardrailPreOutput
from app.api.contracts.policy_versions import PolicyRuleInput
from app.domain.policy import PolicyVersion, PolicyVersionStatus
from app.api.contracts.prompt_versions import PromptGuidanceInput


def test_mutable_defaults_are_not_shared_between_models():
    first = GuardrailPreOutput(passed=True, redacted_text="one")
    second = GuardrailPreOutput(passed=True, redacted_text="two")

    first.pii_flags.append("EMAIL")

    assert second.pii_flags == []


def test_coverage_and_policy_contracts_use_enums():
    coverage = Coverage(uncovered_spans=[], status=CoverageStatus.COMPLETE)
    rule = PolicyRuleInput(
        code="handoff-medical",
        stage=PolicyStage.PRE,
        action=PolicyRuleAction.FORCE_HANDOFF,
        phrases=[" medical advice ", "medical advice"],
    )

    assert coverage.status is CoverageStatus.COMPLETE
    assert rule.phrases == ["medical advice"]


def test_policy_version_rehydrates_typed_rules():
    now = datetime.now(timezone.utc)
    version = PolicyVersion(
        id=uuid4(),
        tenant_id=uuid4(),
        bot_version_id=uuid4(),
        version=1,
        status=PolicyVersionStatus.DRAFT,
        rules=[{
            "code": "block-secret",
            "stage": "POST",
            "action": "REDACT",
            "phrases": ["secret"],
        }],
        created_by="admin",
        updated_by="admin",
        created_at=now,
        updated_at=now,
    )

    assert version.rules[0].stage is PolicyStage.POST
    assert version.rules[0].action is PolicyRuleAction.REDACT


def test_channel_aliases_resolve_to_canonical_identity():
    assert ChannelType.parse(" web_widget ") is ChannelType.WEB_WIDGET
    assert ChannelType.parse("FACEBOOK") is ChannelType.FB_MESSENGER


def test_turn_uses_typed_uncovered_spans():
    now = datetime.now(timezone.utc)
    turn = Turn(
        id=uuid4(),
        conversation_id="conversation-1",
        contact_id="contact-1",
        tenant_id=uuid4(),
        bot_version_id=uuid4(),
        deployment_mode=DeploymentMode.SHADOW,
        channel_type=ChannelType.WEB_WIDGET,
        inbound_message_id="message-1",
        input_text="Need price and warranty",
        status=TurnStatus.PROCESSING,
        coverage_status=CoverageStatus.PARTIAL,
        uncovered_spans=[{"text": "warranty", "reason": "no routed task"}],
        started_at=now,
        updated_at=now,
    )

    assert turn.uncovered_spans == [
        UncoveredSpan(text="warranty", reason="no routed task")
    ]


def test_default_bot_version_id_is_stable_and_tenant_scoped():
    first_tenant = uuid4()
    second_tenant = uuid4()

    assert default_bot_version_id(first_tenant) == default_bot_version_id(first_tenant)
    assert default_bot_version_id(first_tenant) != default_bot_version_id(second_tenant)


def test_default_persona_is_valid_utf8_vietnamese():
    guidance = PromptGuidanceInput(instructions="Trả lời dựa trên tài liệu.")
    assert guidance.persona == "Trợ lý chăm sóc khách hàng thân thiện, ngắn gọn"
