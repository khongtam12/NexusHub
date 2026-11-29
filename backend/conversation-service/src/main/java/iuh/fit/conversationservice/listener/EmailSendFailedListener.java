package iuh.fit.conversationservice.listener;

import iuh.fit.conversationservice.config.RabbitMQConfig;
import iuh.fit.conversationservice.dto.event.EmailSendFailedEvent;
import iuh.fit.conversationservice.outbound.model.OutboundCampaign;
import iuh.fit.conversationservice.outbound.model.RecipientFailureReason;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRecipientRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class EmailSendFailedListener {

    private static final int MAX_ERROR_LENGTH = 500;

    private final OutboundCampaignRecipientRepository recipientRepository;

    @RabbitListener(queues = RabbitMQConfig.EMAIL_FAILED_QUEUE)
    public void handle(EmailSendFailedEvent event) {
        if (event == null || event.getConversationId() == null || event.getConversationId().isBlank()) {
            return;
        }
        OutboundCampaign.campaignIdFromSender(event.getSenderId()).ifPresent(campaignId -> {
            int updated = recipientRepository.markFailedByConversation(
                    event.getConversationId(), campaignId, errorOf(event.getReason()),
                    RecipientFailureReason.DELIVERY_FAILED);
            log.warn("[EMAIL_FAILED] Campaign email failed campaignId={} conversationId={} updated={} reason={}",
                    campaignId, event.getConversationId(), updated, event.getReason());
        });
    }

    private static String errorOf(String reason) {
        String error = reason == null || reason.isBlank() ? "Email delivery failed" : reason;
        return error.length() > MAX_ERROR_LENGTH ? error.substring(0, MAX_ERROR_LENGTH) : error;
    }
}
