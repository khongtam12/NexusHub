-- One-time, recoverable cleanup after deploying SystemRoleBootstrap.
-- Review the SELECT result before running the UPDATE in each environment.

BEGIN;

-- Legacy duplicate system roles must be unreferenced before they are retired.
SELECT r.id, r.name, r.deleted,
       COUNT(DISTINCT m.id) AS member_references,
       COUNT(DISTINCT i.id) AS invitation_references
FROM tenant_custom_role r
LEFT JOIN tenant_member m ON m.custom_role_id = r.id
LEFT JOIN tenant_invitation i ON i.custom_role_id = r.id
WHERE r.is_system = true
  AND r.id NOT IN ('SYS_OWNER', 'SYS_ADMIN', 'SYS_AGENT')
GROUP BY r.id, r.name, r.deleted
ORDER BY r.name, r.id;

UPDATE tenant_custom_role r
SET deleted = true,
    deleted_at = CURRENT_TIMESTAMP,
    updated_at = CURRENT_TIMESTAMP
WHERE r.is_system = true
  AND r.id NOT IN ('SYS_OWNER', 'SYS_ADMIN', 'SYS_AGENT')
  AND NOT EXISTS (SELECT 1 FROM tenant_member m WHERE m.custom_role_id = r.id)
  AND NOT EXISTS (SELECT 1 FROM tenant_invitation i WHERE i.custom_role_id = r.id);

-- These rows are safe candidates for removing a copied permission snapshot.
-- A non-equal value may be a real per-member override and must be reviewed.
SELECT m.id, m.tenant_id, m.user_id, m.custom_role_id,
       (m.custom_permissions = r.permissions) AS exact_role_snapshot
FROM tenant_member m
JOIN tenant_custom_role r ON r.id = m.custom_role_id
WHERE m.custom_permissions IS NOT NULL;

UPDATE tenant_member m
SET custom_permissions = NULL
FROM tenant_custom_role r
WHERE r.id = m.custom_role_id
  AND m.custom_permissions = r.permissions;

UPDATE tenant_invitation i
SET custom_permissions = NULL
FROM tenant_custom_role r
WHERE r.id = i.custom_role_id
  AND i.custom_permissions = r.permissions;

COMMIT;

-- After committing, evict only affected keys where possible:
--   perm:{tenantId}:{userId}
--   member-role:{tenantId}:{userId}
