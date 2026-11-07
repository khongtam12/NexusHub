package iuh.fit.conversationservice.listener;

import iuh.fit.conversationservice.dto.event.EmailSentEvent;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.outbound.model.OutboundCampaign;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRepository;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRecipientRepository;
import iuh.fit.conversationservice.repository.ConversationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

@Component
@RequiredArgsConstructor
@Slf4j
public class EmailSentListener {
        private final ConversationRepository conversationRepository;
        private final MessageSavePublisher publisher;
        private final OutboundCampaignRecipientRepository campaignRecipientRepository;
        private final OutboundCampaignRepository campaignRepository;
        private final Clock clock;

        @RabbitListener(queues = "email.sent")
        @Transactional
        public void handle(EmailSentEvent event) {
                if (event.getConversationId() == null || event.getConversationId().isBlank()) {
                        log.info("[EMAIL_SENT] Skip event without conversation eventId={}", event.getEventId());
                        return;
                }
                Conversation conversation = conversationRepository
                                .findById(event.getConversationId())
                                .orElseThrow(() -> new IllegalArgumentException(
                                                "Conversation not found: "
                                                                + event.getConversationId()));
                if (!conversation.getTenantId().equals(event.getTenantId())) {
                        throw new IllegalArgumentException("Tenant mismatch");
                }
                if (conversation.getOutboundCampaignId() != null) {
                        if (isBlank(conversation.getEmailThreadId()) && !isBlank(event.getProviderMessageId())) {
                                conversation.setEmailThreadId(event.getProviderMessageId());
                                conversationRepository.save(conversation);
                        }
                        campaignRecipientRepository.markSentByConversation(conversation.getId(), clock.instant());
                }
                publisher.publish(event, campaignSenderName(event.getSenderId()));
                log.info(
                                "[EMAIL_SENT] Save event published conversationId={} messageId={}",
                                event.getConversationId(),
                                event.getProviderMessageId());

        }

        private String campaignSenderName(String senderId) {
                return OutboundCampaign.campaignIdFromSender(senderId)
                                .flatMap(campaignRepository::findById)
                                .map(OutboundCampaign::getName)
                                .orElse(null);
        }

        private static boolean isBlank(String value) {
                return value == null || value.isBlank();
        }
}
