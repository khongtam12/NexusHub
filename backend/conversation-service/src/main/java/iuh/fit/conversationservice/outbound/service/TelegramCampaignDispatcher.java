package iuh.fit.conversationservice.outbound.service;

import feign.FeignException;
import iuh.fit.conversationservice.client.MessageServiceClient;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.outbound.dto.OutboundMessageRequest;
import iuh.fit.conversationservice.outbound.model.CampaignChannel;
import iuh.fit.conversationservice.outbound.model.OutboundCampaign;
import iuh.fit.conversationservice.outbound.model.OutboundCampaignRecipient;
import iuh.fit.conversationservice.repository.ConversationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.Map;
import java.util.Optional;

@Slf4j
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
    public PreparedDelivery prepare(OutboundCampaign campaign, OutboundCampaignRecipient recipient,
            CampaignSenderValidator.Sender sender) {
        String text = renderer.renderText(campaign.getBody(), recipient);
        if (text.isEmpty()) {
            throw new EmptyCampaignContentException("Message content is empty after rendering variables");
        }
        Optional<Conversation> open = conversationRepository
                .findActiveConversationsByContactIdAndChannelTypeAndChannelId(campaign.getTenantId(),
                        recipient.getContactId(), CampaignChannel.TELEGRAM.name(), campaign.getChannelId())
                .stream()
                .findFirst();
        Conversation conversation = open.orElseGet(() -> conversationFactory.createClosed(campaign, recipient, text, null));

        recipient.setConversationId(conversation.getId());
        recipient.setDispatchedAt(clock.instant());

        OutboundMessageRequest request = OutboundMessageRequest.builder()
                .conversationId(conversation.getId())
                .tenantId(campaign.getTenantId())
                .direction("OUTBOUND")
                .senderType("AGENT")
                .senderId(campaign.senderId())
                .senderName(campaign.getName())
                .messageType("TEXT")
                .content(text)
                .payload(Map.of("campaignId", campaign.getId(), "campaignName", campaign.getName()))
                .build();
        return new PreparedDelivery(conversation.getId(), open.isEmpty(), () -> send(request));
    }

    private DeliveryOutcome send(OutboundMessageRequest request) {
        try {
            messageServiceClient.sendMessage(request);
            return DeliveryOutcome.SENT;
        } catch (FeignException ex) {
            if (ex.status() > 0) {
                log.warn("message-service từ chối tin chiến dịch conversationId={} status={}",
                        request.getConversationId(), ex.status());
                return DeliveryOutcome.REJECTED;
            }
            log.warn("Không xác định được kết quả gửi tin chiến dịch conversationId={}: {}",
                    request.getConversationId(), ex.getMessage());
            return DeliveryOutcome.DISPATCHED;
        }
    }
}
