package iuh.fit.conversationservice.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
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
        name = "conversation_metrics",
        indexes = {
                @Index(name = "idx_metrics_tenant_created", columnList = "tenant_id,created_at"),
                @Index(name = "idx_metrics_tenant_resolved", columnList = "tenant_id,first_resolved_at")
        }
)
public class ConversationMetrics {
    @Id
    @Column(name = "conversation_id", length = 36)
    private String conversationId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "conversation_id")
    @JsonIgnore
    @ToString.Exclude
    private Conversation conversation;

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "first_handoff_at")
    private LocalDateTime firstHandoffAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "first_handoff_trigger")
    private StateTrigger firstHandoffTrigger;

    @Column(name = "first_assigned_at")
    private LocalDateTime firstAssignedAt;

    @Column(name = "first_agent_reply_at")
    private LocalDateTime firstAgentReplyAt;

    @Column(name = "first_agent_reply_by", length = 36)
    private String firstAgentReplyBy;

    @Column(name = "first_resolved_at")
    private LocalDateTime firstResolvedAt;

    @Builder.Default
    @Column(name = "reopen_count", nullable = false)
    private int reopenCount = 0;

    @Builder.Default
    @Column(name = "transfer_count", nullable = false)
    private int transferCount = 0;

    @Builder.Default
    @Column(name = "inbound_message_count", nullable = false)
    private int inboundMessageCount = 0;

    @Builder.Default
    @Column(name = "agent_message_count", nullable = false)
    private int agentMessageCount = 0;

    @Builder.Default
    @Column(name = "bot_message_count", nullable = false)
    private int botMessageCount = 0;
}
