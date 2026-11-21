from pymongo import ASCENDING, DESCENDING


async def ensure_unique_tenant_version(collection) -> None:
    """Keep the legacy lookup index while enforcing uniqueness for new writes."""
    legacy = (await collection.index_information()).get("tenant_id_1_version_-1")
    # Direction affects index ordering, not which (tenant_id, version) pairs
    # are duplicates. Use a distinct key pattern only for legacy collections.
    direction = ASCENDING if legacy is not None and not legacy.get("unique") else DESCENDING
    await collection.create_index([("tenant_id", ASCENDING), ("version", direction)], unique=True)


class DraftRevisionConflictError(RuntimeError):
    """The draft was superseded by another writer before this revision committed."""


class GoldenCaseLifecycleConflictError(RuntimeError):
    """A Golden Case cannot change while a suite owns its approved snapshot."""

