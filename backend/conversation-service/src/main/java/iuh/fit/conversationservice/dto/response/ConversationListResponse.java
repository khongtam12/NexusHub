package iuh.fit.conversationservice.dto.response;

import iuh.fit.conversationservice.model.ConversationStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConversationListResponse {
    private String id;
    private String contactId;
    private String contactName;
    private String contactAvatarUrl;
    private String channelType;
    private String channelId;
    private ConversationStatus status;
    private String assignedAgentId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime closedAt;
    private Boolean isSpam;
    private String lastReadMessageId;
    private LocalDateTime lastHandoffAt;
    private String lastMessageContent;
    private LocalDateTime lastMessageSentAt;
    private String lastMessageSenderType;
    private Integer unreadCount;
    private String inboxId;
    private String inboxName;
    private Integer version;
    /** Mục tiêu SLA gấp nhất đang mở; null nếu không có (chỉ có ở các endpoint đọc của inbox). */
    private SlaSummary sla;
    /** Ticket của hội thoại (null nếu chưa là ticket). */
    private TicketSummary ticket;
}
