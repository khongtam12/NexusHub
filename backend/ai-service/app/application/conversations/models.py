from dataclasses import dataclass

from app.domain.pipeline.contracts import TaskResultForAssembly


@dataclass
class TaskOutcome:
    result: TaskResultForAssembly
    reason: str | None
    sources: list[str]
