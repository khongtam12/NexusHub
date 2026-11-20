from __future__ import annotations

from typing import Any

from pydantic import BaseModel, ConfigDict, Field


class ReleaseGateResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    code: str
    title: str
    passed: bool
    blocking: bool = True
    detail: str
    action_tab: str = Field(alias="actionTab")
    evidence: dict[str, Any] = Field(default_factory=dict)


class ReleasePreflightResponse(BaseModel):
    ready: bool
    gates: list[ReleaseGateResponse] = Field(default_factory=list)
