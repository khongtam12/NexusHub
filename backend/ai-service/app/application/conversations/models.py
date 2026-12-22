from dataclasses import dataclass

from app.domain.pipeline.contracts import TaskResultForAssembly


@dataclass
class TaskOutcome:
    result: TaskResultForAssembly
    reason: str | None
    sources: list[str]
    # Only complete, verified knowledge or successful public tool results
    # may be sent to the optional synthesis model.
    synthesis_eligible: bool = False
