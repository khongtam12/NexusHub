package iuh.fit.notificationservice.listener;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.notificationservice.config.RabbitMQConfig;
import iuh.fit.notificationservice.dto.event.EmailSendFailedEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.retry.RejectAndDontRequeueRecoverer;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

@Component
@Slf4j
public class EmailOutboundFailureRecoverer extends RejectAndDontRequeueRecoverer {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final RabbitTemplate rabbitTemplate;

    public EmailOutboundFailureRecoverer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    @Override
    public void recover(Message message, Throwable cause) {
        publishFailure(message, cause);
        super.recover(message, cause);
    }

    private void publishFailure(Message message, Throwable cause) {
        try {
            JsonNode body = MAPPER.readTree(message.getBody());
            String conversationId = text(body, "conversationId");
            if (conversationId == null || conversationId.isBlank()) {
                return;
            }
            Throwable root = NestedExceptionUtils.getMostSpecificCause(cause);
            EmailSendFailedEvent event = EmailSendFailedEvent.builder()
                    .eventId(UUID.randomUUID().toString())
                    .outboundEventId(text(body, "eventId"))
                    .tenantId(text(body, "tenantId"))
                    .conversationId(conversationId)
                    .senderId(text(body, "senderId"))
                    .mailboxConnectionId(text(body, "mailboxConnectionId"))
                    .reason(root.getMessage())
                    .failedAt(Instant.now())
                    .build();
            rabbitTemplate.convertAndSend(RabbitMQConfig.EMAIL_FAILED_QUEUE, event);
        } catch (Exception e) {
            log.error("[EMAIL_OUTBOUND] Could not publish email.failed event", e);
        }
    }

    private static String text(JsonNode body, String field) {
        JsonNode node = body.get(field);
        return node == null || node.isNull() ? null : node.asText();
    }
}
