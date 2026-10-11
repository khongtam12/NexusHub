package iuh.fit.channelservice.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "channel_inbound_outbox", uniqueConstraints = @UniqueConstraint(name = "uk_channel_inbound_outbox_provider_channel_external", columnNames = {
        "provider", "channel_id", "external_event_id" }))
public class ChannelInboundOutbox {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;
    @Column(nullable = false, length = 32)
    private String provider;
    @Column(name = "channel_id", nullable = false, length = 64)
    private String channelId;
    @Column(name = "external_event_id", nullable = false, length = 255)
    private String externalEventId;
    @Column(name = "payload_json", nullable = false, columnDefinition = "TEXT")
    private String payloadJson;
    @Enumerated(EnumType.STRING)
    // Nullable for a zero-downtime schema update; old rows are treated as MESSAGE_CREATED.
    @Column(name = "event_type", length = 32)
    @Builder.Default
    private ChannelInboundOutboxEventType eventType = ChannelInboundOutboxEventType.MESSAGE_CREATED;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ChannelInboundOutboxStatus status;
    @Column(name = "retry_count", nullable = false)
    private int retryCount;
    @Column(name = "next_retry_at")
    private Instant nextRetryAt;
    @Column(name = "last_error", length = 1000)
    private String lastError;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "published_at")
    private Instant publishedAt;

    @PrePersist
    void beforeInsert() {
        if (createdAt == null)
            createdAt = Instant.now();
    }
}
