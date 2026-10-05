package iuh.fit.identityservice.dto.request;

import iuh.fit.identityservice.model.enums.AdminAuditAction;
import iuh.fit.identityservice.model.enums.AdminAuditOutcome;
import iuh.fit.identityservice.model.enums.SystemRole;

public record InternalAuditLogRequest(
        String actorUserId,
        String actorEmail,
        SystemRole actorRole,
        AdminAuditAction action,
        String targetType,
        String targetId,
        String valueBefore,
        String valueAfter,
        String reason,
        AdminAuditOutcome outcome,
        String ipAddress,
        String userAgent) {
}
