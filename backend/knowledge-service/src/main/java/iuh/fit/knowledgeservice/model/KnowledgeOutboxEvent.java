package iuh.fit.knowledgeservice.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "knowledge_outbox_events", indexes = {
        @Index(name = "idx_koutbox_status_retry", columnList = "status,next_retry_at,created_at"),
        @Index(name = "idx_koutbox_aggregate_id", columnList = "aggregate_id")
})
public class KnowledgeOutboxEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;


    @Column(name = "aggregate_id", nullable = false)
    private String aggregateId;


    @Column(name = "event_type", nullable = false)
    private String eventType;


    @Column(name = "payload", nullable = false, columnDefinition = "TEXT")
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private OutboxStatus status = OutboxStatus.PENDING;

    @Column(nullable = false)
    @Builder.Default
    private int attempts = 0;


    @Column(name = "max_attempts", nullable = false)
    @Builder.Default
    private int maxAttempts = 6;

    @Column(name = "next_retry_at")
    private LocalDateTime nextRetryAt;

    @Column(name = "last_error", columnDefinition = "TEXT")
    private String lastError;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
        if (this.nextRetryAt == null) {
            this.nextRetryAt = this.createdAt;
        }
    }
}
