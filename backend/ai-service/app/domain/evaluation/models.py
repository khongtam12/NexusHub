from __future__ import annotations

from enum import Enum


class VerifierVerdict(str, Enum):
    SUPPORTED = "SUPPORTED"
    UNSUPPORTED = "UNSUPPORTED"
    CONFLICTING = "CONFLICTING"
    NOT_CHECKED = "NOT_CHECKED"

