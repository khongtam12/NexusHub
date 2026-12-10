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
public class ConversationDetailResponse {
    private String id;
    private String tenantId;
    private String contactId;
    private String contactName;
    private String contactEmail;
    private String contactPhone;
    private String contactAvatarUrl;
    private String contactCompany;
    private String contactType;
    private String contactStatus;
    private LocalDateTime contactLastActivityAt;
    private String emailFrom;
    private String emailSubject;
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
    private boolean awaitingHumanHandoff;
    private String outboundCampaignId;
    private String outboundCampaignName;
    private Integer unreadCount;
    private String lastMessageContent;
    private LocalDateTime lastMessageSentAt;
    private String lastMessageSenderType;
    private String inboxId;
    private String inboxName;
    private Integer version;
    /** Mục tiêu SLA gấp nhất đang mở; null nếu không có (chỉ có ở các endpoint đọc của inbox). */
    private SlaSummary sla;
    private TicketSummary ticket;
    private Boolean selfAssignOnReply;
    private Boolean presenceEnabled;
    private String emailChannelId;
    private String emailChannelStatus;
    private Boolean emailChannelCanSend;
    private String emailChannelUnavailableReason;
    private String channelStatus;
    private Boolean channelCanSend;
    private String channelUnavailableReason;
    private String brandId;
}
