package iuh.fit.workspaceservice.dto.response;

import java.time.LocalDateTime;

public record AiCreditAdjustmentResponse(
        String id,
        String tenantId,
        long creditsDelta,
        long activeDeltaTotal,
        LocalDateTime expiresAt,
        String reason,
        String actorUserId,
        LocalDateTime createdAt
) {
}

