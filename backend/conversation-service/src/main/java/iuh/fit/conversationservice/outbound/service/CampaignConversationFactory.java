package iuh.fit.conversationservice.outbound.service;

import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.outbound.model.OutboundCampaign;
import iuh.fit.conversationservice.outbound.model.OutboundCampaignRecipient;
import iuh.fit.conversationservice.repository.ConversationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
public class CampaignConversationFactory {

    private static final int PREVIEW_LENGTH = 200;

    private final ConversationRepository conversationRepository;

    public Conversation createClosed(OutboundCampaign campaign, OutboundCampaignRecipient recipient,
            String preview, EmailFields email) {
        LocalDateTime now = LocalDateTime.now();
        Conversation conversation = Conversation.builder()
                .tenantId(campaign.getTenantId())
                .contactId(recipient.getContactId())
                .channelType(campaign.getChannel().name())
                .channelId(campaign.getChannelId())
                .inbox(campaign.getReplyInbox())
                .status(ConversationStatus.RESOLVED)
                .closedAt(now)
                .createdAt(now)
                .updatedAt(now)
                .lastMessageContent(truncate(preview))
                .lastMessageSentAt(now)
                .lastMessageSenderType("AGENT")
                .outboundCampaignId(campaign.getId())
                .unreadCount(0)
                .build();
        if (email != null) {
            conversation.setEmailSubject(email.subject());
            conversation.setEmailMailbox(email.mailboxEmail());
            conversation.setMailboxConnectionId(email.mailboxConnectionId());
        }
        return conversationRepository.save(conversation);
    }

    public record EmailFields(String subject, String mailboxEmail, String mailboxConnectionId) {
    }

    private static String truncate(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= PREVIEW_LENGTH ? trimmed : trimmed.substring(0, PREVIEW_LENGTH);
    }
}
