"""Canonical channel identities used at AI-service boundaries."""

from __future__ import annotations

from enum import Enum

from pydantic import BaseModel


class ChannelType(str, Enum):
    WEB_WIDGET = "WEB_WIDGET"
    TELEGRAM = "TELEGRAM"
    FB_MESSENGER = "FB_MESSENGER"
    INSTAGRAM = "INSTAGRAM"
    EMAIL = "EMAIL"
    ZALO_BOT = "ZALO_BOT"

    @classmethod
    def _missing_(cls, value: object):
        normalized = str(value or "").strip().upper()
        aliases = {
            "WEB": cls.WEB_WIDGET,
            "WIDGET": cls.WEB_WIDGET,
            "FACEBOOK": cls.FB_MESSENGER,
            "MESSENGER": cls.FB_MESSENGER,
            "IG": cls.INSTAGRAM,
            "INSTAGRAM_DM": cls.INSTAGRAM,
        }
        return aliases.get(normalized) or cls._value2member_map_.get(normalized)

    @classmethod
    def parse(cls, value: str | "ChannelType" | None) -> "ChannelType":
        return value if isinstance(value, cls) else cls(value or cls.WEB_WIDGET.value)


class KnowledgeAudience(str, Enum):
    """Which knowledge enablement flag retrieval must enforce."""

    FIN = "fin"
    COPILOT = "copilot"


class ChannelIdentity(BaseModel):
    id: str
    channel_type: ChannelType
    display_name: str
    active: bool = True
    target_inbox_id: str | None = None
