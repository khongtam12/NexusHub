package iuh.fit.conversationservice.outbound.service;

import iuh.fit.conversationservice.client.MessageServiceClient;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.outbound.dto.OutboundMessageRequest;
import iuh.fit.conversationservice.outbound.model.CampaignChannel;
import iuh.fit.conversationservice.outbound.model.OutboundCampaign;
import iuh.fit.conversationservice.outbound.model.OutboundCampaignRecipient;
import iuh.fit.conversationservice.outbound.model.RecipientStatus;
import iuh.fit.conversationservice.repository.ConversationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class TelegramCampaignDispatcher implements CampaignChannelDispatcher {

    private final ConversationRepository conversationRepository;
    private final CampaignConversationFactory conversationFactory;
    private final CampaignContentRenderer renderer;
    private final MessageServiceClient messageServiceClient;
    private final Clock clock;

    @Override
    public CampaignChannel channel() {
        return CampaignChannel.TELEGRAM;
    }

    @Override
    public void dispatch(OutboundCampaign campaign, OutboundCampaignRecipient recipient,
            CampaignSenderValidator.Sender sender) {
        String text = renderer.renderText(campaign.getBody(), recipient);
        if (text.isEmpty()) {
            throw new IllegalStateException("Message content is empty after rendering variables");
        }
        Conversation conversation = conversationRepository
                .findActiveConversationsByContactIdAndChannelTypeAndChannelId(campaign.getTenantId(),
                        recipient.getContactId(), CampaignChannel.TELEGRAM.name(), campaign.getChannelId())
                .stream()
                .findFirst()
                .orElseGet(() -> conversationFactory.createClosed(campaign, recipient, text, null));

        Instant now = clock.instant();
        recipient.setConversationId(conversation.getId());
        recipient.setDispatchedAt(now);

        messageServiceClient.sendMessage(OutboundMessageRequest.builder()
                .conversationId(conversation.getId())
                .tenantId(campaign.getTenantId())
                .direction("OUTBOUND")
                .senderType("AGENT")
                .senderId(campaign.senderId())
                .senderName(campaign.getName())
                .messageType("TEXT")
                .content(text)
                .payload(Map.of("campaignId", campaign.getId(), "campaignName", campaign.getName()))
                .build());

        recipient.setStatus(RecipientStatus.SENT);
        recipient.setSentAt(now);
    }
}
