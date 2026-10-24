from datetime import datetime, timezone
from uuid import uuid4

import pytest
from pydantic import ValidationError

from app.domain.channels import ChannelType
from app.domain.conversation.models import CoverageStatus, Turn, TurnStatus
from app.domain.deployment import DeploymentMode
from app.infrastructure.persistence.mappers.conversation import turn_from_document, turn_to_document
from app.infrastructure.persistence.patches import TurnPatch


def _turn() -> Turn:
    now = datetime.now(timezone.utc)
    return Turn(
        id=uuid4(),
        conversation_id="conversation-1",
        contact_id="contact-1",
        tenant_id=uuid4(),
        bot_version_id=uuid4(),
        deployment_mode=DeploymentMode.SHADOW,
        channel_type=ChannelType.WEB_WIDGET,
        inbound_message_id="message-1",
        input_text="What is the price?",
        status=TurnStatus.PROCESSING,
        coverage_status=CoverageStatus.COMPLETE,
        started_at=now,
        updated_at=now,
    )


def test_turn_document_round_trip_preserves_domain_types():
    original = _turn()

    restored = turn_from_document(turn_to_document(original).model_dump())

    assert restored == original
    assert restored.status is TurnStatus.PROCESSING
    assert restored.channel_type is ChannelType.WEB_WIDGET


def test_turn_patch_rejects_unknown_database_fields():
    with pytest.raises(ValidationError):
        TurnPatch.model_validate({"unexpected_field": "must not be persisted"})
