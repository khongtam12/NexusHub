from __future__ import annotations

from datetime import datetime
from uuid import UUID

from pydantic import BaseModel, Field


class HandoffSettings(BaseModel):
    tenant_id: UUID
    bot_version_id: UUID
    configured: bool = False
    max_clarification_attempts: int = Field(default=2, ge=0, le=5)
    attach_conversation_summary: bool = True
    customer_message_enabled: bool = True
    customer_message: str = Field(
        default="Tôi đang chuyển bạn tới nhân viên hỗ trợ. Vui lòng chờ trong giây lát.",
        min_length=1,
        max_length=500,
    )
    updated_by: str | None = None
    updated_at: datetime | None = None
