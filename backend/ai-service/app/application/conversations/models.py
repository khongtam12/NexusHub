from dataclasses import dataclass

from app.schemas.pipeline import TaskResultForAssembly


@dataclass
class TaskOutcome:
    result: TaskResultForAssembly
    reason: str | None
    sources: list[str]
