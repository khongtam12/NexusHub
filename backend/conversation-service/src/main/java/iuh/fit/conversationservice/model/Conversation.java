package iuh.fit.conversationservice.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "conversations", indexes = {
        @Index(name = "idx_conversation_tenant_contact", columnList = "tenant_id, contact_id")
})
public class Conversation {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "contact_id")
    private String contactId;

    @Column(name = "channel_type")
    private String channelType;

    /**
     * Kênh cụ thể (tenant_channels.id) mà cuộc hội thoại này thuộc về. Một tenant có
     * thể có nhiều kênh cùng loại (nhiều bot Telegram, nhiều widget), nên channelType
     * không đủ để biết phải gửi tin trả lời của agent ra đâu.
     */
    @Column(name = "channel_id", length = 36)
    private String channelId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "inbox_id")
    private TeamInbox inbox;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private ConversationStatus status;

    @Column(name = "assigned_agent_id")
    private String assignedAgentId;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    @Column(name = "is_spam")
    private Boolean isSpam;

    @Column(name = "last_read_message_id")
    private String lastReadMessageId;

    @Column(name = "last_handoff_at")
    private LocalDateTime lastHandoffAt;

    @Column(name = "human_handoff_token", length = 36)
    @JsonIgnore
    private String humanHandoffToken;

    public boolean hasHumanHandoff() {
        return humanHandoffToken != null;
    }

    @Column(name = "last_away_message_at")
    private LocalDateTime lastAwayMessageAt;

    @Column(name = "last_message_content", columnDefinition = "TEXT")
    private String lastMessageContent;

    @Column(name = "last_message_sent_at")
    private LocalDateTime lastMessageSentAt;

    @Column(name = "last_message_sender_type")
    private String lastMessageSenderType;

    @Column(name = "email_subject")
    private String emailSubject;
    @Column(name = "email_thread_id", length = 512)
    private String emailThreadId;
    @Column(name = "email_from")
    private String emailFrom;

    @Column(name = "email_mailbox")
    private String emailMailbox;

    @Column(name = "mailbox_connection_id", length = 64)
    private String mailboxConnectionId;

    @Column(name = "outbound_campaign_id", length = 36)
    private String outboundCampaignId;

    @Column(name = "unread_count", nullable = false)
    @Builder.Default
    private Integer unreadCount = 0;

    @Version
    private int version;

    @OneToMany(mappedBy = "conversation", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @Builder.Default
    private List<ConversationStateTransition> stateTransitions = new ArrayList<>();
    @OneToMany(mappedBy = "conversation", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @Builder.Default
    private List<ConversationMention> mentions = new ArrayList<>();
    @PrePersist
    @PreUpdate
    public void ensureNonNullUnreadCount() {
        if (this.unreadCount == null) {
            this.unreadCount = 0;
        }
    }
}
