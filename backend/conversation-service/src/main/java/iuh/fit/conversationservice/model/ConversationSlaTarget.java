package iuh.fit.conversationservice.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** Một mục tiêu SLA (FRT, NRT hoặc TTR) đang chạy hoặc đã kết thúc trên một hội thoại. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "conversation_sla_targets", indexes = {
        @Index(name = "idx_sla_targets_conversation", columnList = "conversation_id"),
        @Index(name = "idx_sla_targets_due", columnList = "tenant_id, status, due_at"),
        @Index(name = "idx_sla_targets_warn", columnList = "tenant_id, status, warn_at")
})
public class ConversationSlaTarget {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_conversationslatarget_conversation_id"))
    private ConversationSla sla;

    public String getConversationId() {
        return sla == null ? null : sla.getConversationId();
    }

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SlaMetric metric;

    @Column(name = "target_minutes", nullable = false)
    private int targetMinutes;

    @Column(name = "business_hours_only", nullable = false)
    private boolean businessHoursOnly;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    /** Thời điểm chuyển sang "sắp trễ" (đã dùng 80% thời gian mục tiêu). */
    @Column(name = "warn_at", nullable = false)
    private Instant warnAt;

    @Column(name = "due_at", nullable = false)
    private Instant dueAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SlaTargetStatus status;
}
