"""Canonical channel identities used at AI-service boundaries."""

from __future__ import annotations

from enum import Enum


class ChannelType(str, Enum):
    WEB_WIDGET = "WEB_WIDGET"
    TELEGRAM = "TELEGRAM"
    FB_MESSENGER = "FB_MESSENGER"
    EMAIL = "EMAIL"

    @classmethod
    def _missing_(cls, value: object):
        normalized = str(value or "").strip().upper()
        aliases = {
            "WEB": cls.WEB_WIDGET,
            "WIDGET": cls.WEB_WIDGET,
            "FACEBOOK": cls.FB_MESSENGER,
            "MESSENGER": cls.FB_MESSENGER,
        }
        return aliases.get(normalized) or cls._value2member_map_.get(normalized)

    @classmethod
    def parse(cls, value: str | "ChannelType" | None) -> "ChannelType":
        return value if isinstance(value, cls) else cls(value or cls.WEB_WIDGET.value)


class KnowledgeAudience(str, Enum):
    """Which knowledge enablement flag retrieval must enforce."""

    FIN = "fin"
    COPILOT = "copilot"
