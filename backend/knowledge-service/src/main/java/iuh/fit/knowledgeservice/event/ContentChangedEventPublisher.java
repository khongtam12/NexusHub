package iuh.fit.knowledgeservice.event;

import iuh.fit.knowledgeservice.config.RabbitMQConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Chi publish ContentChangedEvent len RabbitMQ SAU KHI transaction da commit
 * thanh cong (AFTER_COMMIT) -- dung pattern
 * AttributeDefinitionDeletedEventPublisher ben taxonomy-service, tranh phat
 * event cho 1 transaction sau do bi rollback.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ContentChangedEventPublisher {

    private final RabbitTemplate rabbitTemplate;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onContentChanged(ContentChangedEvent event) {
        try {
            rabbitTemplate.convertAndSend(RabbitMQConfig.CONTENT_CHANGED_QUEUE, event);
            log.info("Sent ContentChanged event to RabbitMQ: tenantId={}, contentId={}, action={}",
                    event.getTenantId(), event.getContentId(), event.getAction());
        } catch (Exception e) {
            log.error("Failed to send ContentChanged event to RabbitMQ: contentId={}, error={}",
                    event.getContentId(), e.getMessage());
        }
    }
}
