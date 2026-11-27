"""Untrusted provider output: validate a whole plan before scoring or persisting it."""
from graphlib import CycleError, TopologicalSorter
import re
from typing import Annotated, Literal

from pydantic import BaseModel, ConfigDict, Field, StringConstraints

from app.domain.pipeline.contracts import RouterInput

Identifier = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=80)]
Intent = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=512)]


class StrictOutput(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, allow_inf_nan=False, hide_input_in_errors=True)


class InvalidModelOutput(ValueError):

    def __init__(self, stage: Literal["router", "coverage"]):
        self.reason = f"{stage}_output_invalid"
        super().__init__(self.reason)


class Param(StrictOutput):
    key: Identifier
    value: Intent


class Step(StrictOutput):
    id: Identifier
    track: Literal["info", "read", "action"]
    task: Identifier
    query: Intent
    params: list[Param] = Field(max_length=16)
    depends_on: list[Identifier] = Field(max_length=12)


class SignalOutput(StrictOutput):
    sentiment: float
    urgency: Literal["LOW", "MEDIUM", "HIGH"]


class Plan(StrictOutput):
    tasks: list[Step] = Field(min_length=1, max_length=12)
    signals: SignalOutput


class CoverageOutput(StrictOutput):
    uncovered_spans: list[Intent] = Field(max_length=24)


def validate_plan(raw: str, data: RouterInput) -> Plan:
    plan = Plan.model_validate_json(raw)
    ids = {step.id for step in plan.tasks}
    if len(ids) != len(plan.tasks):
        raise ValueError("duplicate task id")
    graph = TopologicalSorter()
    for step in plan.tasks:
        deps = set(step.depends_on)
        if not deps <= ids or len(deps) != len(step.depends_on):
            raise ValueError("invalid task dependency")
        graph.add(step.id, *deps)
        if step.track == "info" or step.task == "unknown":
            if step.params or (step.track == "info" and step.task != "NONE"):
                raise ValueError("invalid tool for track")
            continue
        schema = data.tool_param_schemas.get(step.task)
        if (schema is None or step.task == "NONE"
                or data.tool_tracks.get(step.task) != step.track):
            raise ValueError("tool not allowed for track")
        seen = set()
        for p in step.params:
            prop = schema.get("properties", {}).get(p.key)
            prop_type = prop.get("type") if isinstance(prop, dict) else None
            if p.key in seen or not prop or prop_type not in {"string", "integer", "number", "boolean"}:
                raise ValueError("invalid or duplicate tool param")
            if prop_type == "integer" and not re.fullmatch(r"-?\d+", p.value):
                raise ValueError("invalid integer parameter")
            if prop_type == "number" and not re.fullmatch(r"-?\d+(?:\.\d+)?", p.value):
                raise ValueError("invalid number parameter")
            if prop_type == "boolean" and p.value.lower() not in {"true", "false"}:
                raise ValueError("invalid boolean parameter")
            if prop.get("format") == "email" and not re.fullmatch(r"[^@\s]+@[^@\s]+\.[^@\s]+", p.value):
                raise ValueError("invalid email parameter")
            if prop.get("format") == "email" and p.value.casefold() not in data.redacted_text.casefold():
                raise ValueError("email not supplied in accessible input")
            seen.add(p.key)
    try:
        list(graph.static_order())
    except CycleError:
        raise ValueError("cyclic task dependency") from None
    return plan


def validate_spans(raw: str, source: str) -> list[str]:
    spans = CoverageOutput.model_validate_json(raw).uncovered_spans
    if any(span not in source for span in spans):
        raise ValueError("uncovered span not present in redacted input")
    return list(dict.fromkeys(spans))
