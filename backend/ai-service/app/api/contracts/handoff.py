from __future__ import annotations

from datetime import datetime
from uuid import UUID

from pydantic import BaseModel, Field


class UpdateHandoffSettingsRequest(BaseModel):
    max_clarification_attempts: int = Field(ge=0, le=5)
    attach_conversation_summary: bool
    customer_message_enabled: bool = True
    customer_message: str = Field(
        default="Tôi đang chuyển bạn tới nhân viên hỗ trợ. Vui lòng chờ trong giây lát.",
        min_length=1,
        max_length=500,
    )


class HandoffSettingsResponse(BaseModel):
    tenant_id: UUID
    bot_version_id: UUID
    configured: bool
    max_clarification_attempts: int
    attach_conversation_summary: bool
    customer_message_enabled: bool
    customer_message: str
    updated_by: str | None = None
    updated_at: datetime | None = None
