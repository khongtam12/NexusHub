package iuh.fit.conversationservice.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
        name = "conversation_outbox_events",
        indexes = {
                @Index(name = "idx_outbox_status_retry", columnList = "status,next_retry_at,created_at"),
                @Index(name = "idx_outbox_aggregate_id", columnList = "aggregate_id"),
                @Index(name = "idx_outbox_workspace_id", columnList = "workspace_id")
        }
)
public class ConversationOutboxEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "aggregate_type", nullable = false)
    private String aggregateType;

    @Column(name = "aggregate_id", nullable = false)
    private String aggregateId;

    @Column(name = "workspace_id")
    private String workspaceId;

    @Column(name = "event_type", nullable = false)
    private String eventType;

    @Column(name = "exchange")
    private String exchange;

    @Column(name = "routing_key", nullable = false)
    private String routingKey;


    @Column(name = "payload", nullable = false, columnDefinition = "TEXT")
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    @Builder.Default
    private ConversationOutboxStatus status = ConversationOutboxStatus.PENDING;

    @Column(name = "attempts", nullable = false)
    @Builder.Default
    private int attempts = 0;

    @Column(name = "max_attempts", nullable = false)
    @Builder.Default
    private int maxAttempts = 5;

    @Column(name = "next_retry_at")
    private LocalDateTime nextRetryAt;

    @Column(name = "last_error", columnDefinition = "TEXT")
    private String lastError;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @PrePersist
    public void prePersist() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
        if (this.nextRetryAt == null) {
            this.nextRetryAt = this.createdAt;
        }
        if (this.status == null) {
            this.status = ConversationOutboxStatus.PENDING;
        }
    }
}