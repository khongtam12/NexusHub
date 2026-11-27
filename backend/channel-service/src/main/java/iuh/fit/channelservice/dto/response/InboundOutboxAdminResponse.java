package iuh.fit.channelservice.dto.response;

import iuh.fit.channelservice.model.ChannelInboundOutbox;
import iuh.fit.channelservice.model.ChannelInboundOutboxStatus;
import java.time.Instant;

public record InboundOutboxAdminResponse(String id, String provider, String channelId, String externalEventId,
        ChannelInboundOutboxStatus status, int retryCount, Instant nextRetryAt, String lastError,
        Instant createdAt, Instant publishedAt) {
    public static InboundOutboxAdminResponse from(ChannelInboundOutbox event) {
        return new InboundOutboxAdminResponse(event.getId(), event.getProvider(), event.getChannelId(),
                event.getExternalEventId(),
                event.getStatus(), event.getRetryCount(), event.getNextRetryAt(),
                event.getLastError() == null || event.getLastError().isBlank() ? null
                        : "The event could not be delivered. Check service logs for details.",
                event.getCreatedAt(), event.getPublishedAt());
    }
}
