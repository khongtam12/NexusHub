package iuh.fit.conversationservice.model;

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
@Table(name = "conversations")
public class Conversation {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    private String contactId;
    private String tenantId;
    private String channelType;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "inbox_id")
    private TeamInbox inbox;

    @Enumerated(EnumType.STRING)
    private ConversationStatus status;

    private String assignedAgentId;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime closedAt;
    private Boolean isSpam;

    private String lastReadMessageId;
    private LocalDateTime lastHandoffAt;

    @Column(columnDefinition = "TEXT")
    private String lastMessageContent;
    private LocalDateTime lastMessageSentAt;
    private String lastMessageSenderType;
    @Builder.Default
    @Column(name = "unread_count", nullable = false)
    private Integer unreadCount = 0;


    @Version
    private int version;

    @OneToMany(mappedBy = "conversation", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @Builder.Default
    private List<ConversationStateTransition> stateTransitions = new ArrayList<>();
}
