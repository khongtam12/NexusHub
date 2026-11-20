# Tenant relationship constraints (PostgreSQL)

The conversation service currently creates its base tables using Hibernate.
Hibernate's simple association keys check existence; they do not ensure that
both ends belong to the same tenant. After all base tables exist, apply
`001_tenant_relationships.sql` once per database using a schema-owner role,
before enabling traffic. The script is transactional, does not delete rows,
and intentionally fails if existing associations are inconsistent. Back up
the database and use a maintenance window when applying to an existing system.

Example for local Docker (PowerShell, run from repository root):

```powershell
Get-Content -Raw backend/conversation-service/db/001_tenant_relationships.sql | docker exec -i nexushub-postgres psql -X -v ON_ERROR_STOP=1 -U postgres -d conversation-service
Get-Content -Raw backend/conversation-service/db/test_tenant_relationships.sql | docker exec -i nexushub-postgres psql -X -v ON_ERROR_STOP=1 -U postgres -d conversation-service
```

Only the second script is a repeatable local smoke test. It creates temporary
test rows within a transaction, expects foreign-key violations on cross-tenant
updates, and rolls back. Neither script is automatically executed by Spring.
SLA policy IDs on attached SLAs are intentionally historical snapshots, not
live foreign keys: deleting a policy must not erase a conversation's SLA.
