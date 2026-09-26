package iuh.fit.workspaceservice.dto.internal;

import java.time.Instant;
import java.time.LocalDateTime;

/** Khớp InternalChannelDiagnosticsResponse của channel-service. */
public record ChannelDiagnosticsResponse(
        String id,
        String channelType,
        String displayName,
        boolean active,
        LocalDateTime deletedAt,
        String lastInboundError,
        Instant lastInboundErrorAt) {
}
