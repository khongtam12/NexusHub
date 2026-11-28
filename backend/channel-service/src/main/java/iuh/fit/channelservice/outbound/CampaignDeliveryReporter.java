package iuh.fit.channelservice.outbound;

import iuh.fit.channelservice.config.RabbitMQConfig;
import iuh.fit.channelservice.dto.event.CampaignDeliveryFailedEvent;
import iuh.fit.channelservice.dto.event.MessageCreatedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class CampaignDeliveryReporter {

    static final String CAMPAIGN_SENDER_PREFIX = "system:campaign:";
    private static final int MAX_REASON_LENGTH = 500;

    private final RabbitTemplate rabbitTemplate;

    public void failed(MessageCreatedEvent message, CampaignFailureCode code, String reason) {
        if (message == null || message.getSenderId() == null
                || !message.getSenderId().startsWith(CAMPAIGN_SENDER_PREFIX)
                || message.getConversationId() == null || message.getConversationId().isBlank()) {
            return;
        }
        String messageId = message.getMessageId() != null ? message.getMessageId() : message.getId();
        CampaignDeliveryFailedEvent event = CampaignDeliveryFailedEvent.builder()
                .eventId(UUID.randomUUID().toString())
                .messageId(messageId)
                .conversationId(message.getConversationId())
                .tenantId(message.getTenantId())
                .senderId(message.getSenderId())
                .reasonCode((code != null ? code : CampaignFailureCode.DELIVERY_FAILED).name())
                .reason(truncate(reason))
                .failedAt(Instant.now())
                .build();
        try {
            rabbitTemplate.convertAndSend(RabbitMQConfig.CAMPAIGN_DELIVERY_FAILED_QUEUE, event);
        } catch (RuntimeException ex) {
            log.error("Không báo được tin chiến dịch {} gửi thất bại: {}", messageId, ex.getMessage(), ex);
        }
    }

    private static String truncate(String reason) {
        if (reason == null || reason.isBlank()) {
            return "Delivery failed";
        }
        return reason.length() <= MAX_REASON_LENGTH ? reason : reason.substring(0, MAX_REASON_LENGTH);
    }
}
