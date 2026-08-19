"""Fixed identifiers for the v0.1 demo tenant (scope-v0.1.md §5: "1 tenant
mẫu"). Hard-coded, not generated per run, so re-running the seed script
(task 2.4) re-seeds the same tenant in place instead of creating a new one
every time.
"""

from uuid import UUID

DEMO_TENANT_ID = UUID("00000000-0000-0000-0000-000000000001")
