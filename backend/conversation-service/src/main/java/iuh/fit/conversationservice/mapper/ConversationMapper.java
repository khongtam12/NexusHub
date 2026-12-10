package iuh.fit.conversationservice.mapper;

import iuh.fit.conversationservice.dto.response.ConversationDetailResponse;
import iuh.fit.conversationservice.dto.response.ConversationListResponse;
import iuh.fit.conversationservice.model.Conversation;
import org.springframework.stereotype.Component;

/**
 * Explicit Spring mapper for the core conversation DTOs.
 *
 * Keeping this mapper as a regular component makes application startup
 * independent from IDE-specific annotation-processing output. Other,
 * compile-time MapStruct mappers can continue to use MapStruct normally.
 */
@Component
public class ConversationMapper {
    public ConversationListResponse toConversationListResponse(Conversation conversation) {
        if (conversation == null) {
            return null;
        }
        return ConversationListResponse.builder()
                .id(conversation.getId())
                .contactId(conversation.getContactId())
                .channelType(conversation.getChannelType())
                .channelId(conversation.getChannelId())
                .status(conversation.getStatus())
                .assignedAgentId(conversation.getAssignedAgentId())
                .createdAt(conversation.getCreatedAt())
                .updatedAt(conversation.getUpdatedAt())
                .closedAt(conversation.getClosedAt())
                .isSpam(conversation.getIsSpam())
                .lastReadMessageId(conversation.getLastReadMessageId())
                .lastHandoffAt(conversation.getLastHandoffAt())
                .outboundCampaignId(conversation.getOutboundCampaignId())
                .lastMessageContent(conversation.getLastMessageContent())
                .lastMessageSentAt(conversation.getLastMessageSentAt())
                .lastMessageSenderType(conversation.getLastMessageSenderType())
                .unreadCount(conversation.getUnreadCount())
                .inboxId(conversation.getInbox() != null ? conversation.getInbox().getId() : null)
                .inboxName(conversation.getInbox() != null ? conversation.getInbox().getName() : null)
                .version(conversation.getVersion())
                .build();
    }

    public ConversationDetailResponse toConversationDetailResponse(Conversation conversation) {
        if (conversation == null) {
            return null;
        }
        return ConversationDetailResponse.builder()
                .id(conversation.getId())
                .tenantId(conversation.getTenantId())
                .contactId(conversation.getContactId())
                .emailFrom(conversation.getEmailFrom())
                .emailSubject(conversation.getEmailSubject())
                .channelType(conversation.getChannelType())
                .channelId(conversation.getChannelId())
                .status(conversation.getStatus())
                .assignedAgentId(conversation.getAssignedAgentId())
                .createdAt(conversation.getCreatedAt())
                .updatedAt(conversation.getUpdatedAt())
                .closedAt(conversation.getClosedAt())
                .isSpam(conversation.getIsSpam())
                .lastReadMessageId(conversation.getLastReadMessageId())
                .lastHandoffAt(conversation.getLastHandoffAt())
                .outboundCampaignId(conversation.getOutboundCampaignId())
                .unreadCount(conversation.getUnreadCount())
                .awaitingHumanHandoff(conversation.hasHumanHandoff())
                .lastMessageContent(conversation.getLastMessageContent())
                .lastMessageSentAt(conversation.getLastMessageSentAt())
                .lastMessageSenderType(conversation.getLastMessageSenderType())
                .inboxId(conversation.getInbox() != null ? conversation.getInbox().getId() : null)
                .inboxName(conversation.getInbox() != null ? conversation.getInbox().getName() : null)
                .version(conversation.getVersion())
                .build();
    }
}
