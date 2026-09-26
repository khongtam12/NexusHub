package iuh.fit.channelservice.dto.response;

import java.time.Instant;
import java.time.LocalDateTime;

public record InternalChannelDiagnosticsResponse(
        String id,
        String channelType,
        String displayName,
        boolean active,
        LocalDateTime deletedAt,
        String lastInboundError,
        Instant lastInboundErrorAt) {
}
