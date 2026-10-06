package iuh.fit.workspaceservice.dto.internal;

import iuh.fit.workspaceservice.security.AdminSystemRole;
import iuh.fit.workspaceservice.security.TenantAdminAction;

public record AuditLogRequest(
        String actorUserId,
        String actorEmail,
        AdminSystemRole actorRole,
        TenantAdminAction action,
        String targetType,
        String targetId,
        String valueBefore,
        String valueAfter,
        String reason,
        String outcome,
        String ipAddress,
        String userAgent) {
}
