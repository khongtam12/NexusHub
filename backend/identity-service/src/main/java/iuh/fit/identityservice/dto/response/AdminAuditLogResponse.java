package iuh.fit.identityservice.dto.response;

import iuh.fit.identityservice.model.AdminAuditLog;
import iuh.fit.identityservice.model.enums.AdminAuditAction;
import iuh.fit.identityservice.model.enums.AdminAuditOutcome;
import iuh.fit.identityservice.model.enums.SystemRole;

import java.time.LocalDateTime;

public record AdminAuditLogResponse(
        String id,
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
        String userAgent,
        LocalDateTime createdAt) {

    public static AdminAuditLogResponse from(AdminAuditLog log) {
        return new AdminAuditLogResponse(
                log.getId(),
                log.getActorUserId(),
                log.getActorEmail(),
                log.getActorRole(),
                log.getAction(),
                log.getTargetType(),
                log.getTargetId(),
                log.getValueBefore(),
                log.getValueAfter(),
                log.getReason(),
                log.getOutcome(),
                log.getIpAddress(),
                log.getUserAgent(),
                log.getCreatedAt());
    }
}
