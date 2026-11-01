package iuh.fit.identityservice.dto.response;

import java.time.LocalDateTime;

public record SessionResponse(
        String sessionId,
        String userAgent,
        String ipAddress,
        LocalDateTime startedAt,
        LocalDateTime lastActiveAt,
        boolean current) {
}
