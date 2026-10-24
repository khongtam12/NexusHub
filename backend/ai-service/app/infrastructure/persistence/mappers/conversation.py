from __future__ import annotations

from app.domain.conversation.models import Task, Turn
from app.infrastructure.persistence.documents.conversation import TaskDocument, TurnDocument


def turn_to_document(turn: Turn) -> TurnDocument:
    return TurnDocument.model_validate(turn.model_dump(mode="json"))


def turn_from_document(document: dict) -> Turn:
    payload = dict(document)
    payload.pop("_id", None)
    return Turn.model_validate(TurnDocument.model_validate(payload).model_dump())


def task_to_document(task: Task) -> TaskDocument:
    return TaskDocument.model_validate(task.model_dump(mode="json"))


def task_from_document(document: dict) -> Task:
    payload = dict(document)
    payload.pop("_id", None)
    return Task.model_validate(TaskDocument.model_validate(payload).model_dump())

