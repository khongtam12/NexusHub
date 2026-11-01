class DraftRevisionConflictError(RuntimeError):
    """The draft was superseded by another writer before this revision committed."""


class GoldenCaseLifecycleConflictError(RuntimeError):
    """A Golden Case cannot change while a suite owns its approved snapshot."""

