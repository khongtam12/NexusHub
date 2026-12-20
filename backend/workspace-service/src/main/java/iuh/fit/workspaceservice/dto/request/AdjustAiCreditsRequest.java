package iuh.fit.workspaceservice.dto.request;

import java.time.LocalDateTime;

public record AdjustAiCreditsRequest(
        Long creditsDelta,
        LocalDateTime expiresAt,
        String reason
) {
}

