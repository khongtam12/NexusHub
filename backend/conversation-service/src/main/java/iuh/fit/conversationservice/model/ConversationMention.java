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
        name = "conversation_mentions",
        indexes = {
                @Index(name = "idx_mention_agent_read_created", columnList = "mentioned_agent_id,is_read,created_at"),
                @Index(name = "idx_mention_conversation", columnList = "conversation_id"),
                @Index(name = "idx_mention_message", columnList = "message_id")
        }
)
public class ConversationMention {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "conversation_id", nullable = false)
    private Conversation conversation;

    @Column(name = "message_id", nullable = false, length = 36)
    private String messageId;

    @Column(name = "mentioned_agent_id", nullable = false, length = 36)
    private String mentionedAgentId;

    @Column(name = "mentioned_by_agent_id", length = 36)
    private String mentionedByAgentId;

    @Column(name = "is_internal", nullable = false)
    @Builder.Default
    private Boolean internal = true;

    @Column(name = "is_read", nullable = false)
    @Builder.Default
    private Boolean isRead = false;

    @Column(name = "preview", columnDefinition = "TEXT")
    private String preview;

    @Column(name = "read_at")
    private LocalDateTime readAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    public void prePersist() {
        LocalDateTime now = LocalDateTime.now();
        if (this.createdAt == null) this.createdAt = now;
        if (this.updatedAt == null) this.updatedAt = now;
        if (this.isRead == null) this.isRead = false;
        if (this.internal == null) this.internal = true;
    }

    @PreUpdate
    public void preUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
