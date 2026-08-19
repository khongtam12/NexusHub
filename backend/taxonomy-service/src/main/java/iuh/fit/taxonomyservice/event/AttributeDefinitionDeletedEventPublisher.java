package iuh.fit.taxonomyservice.event;

import iuh.fit.taxonomyservice.config.RabbitMQConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Chi publish AttributeDefinitionDeletedEvent len RabbitMQ SAU KHI transaction xoa
 * da commit thanh cong (AFTER_COMMIT), dung pattern ContactMergedEventPublisher ben
 * contact-service - tranh phat event cho 1 transaction sau do bi rollback.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AttributeDefinitionDeletedEventPublisher {

    private final RabbitTemplate rabbitTemplate;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAttributeDefinitionDeleted(AttributeDefinitionDeletedEvent event) {
        try {
            rabbitTemplate.convertAndSend(RabbitMQConfig.ATTRIBUTE_DEFINITION_DELETED_QUEUE, event);
            log.info("Sent AttributeDefinitionDeleted event to RabbitMQ: tenantId={}, attributeId={}, attributeKey={}",
                    event.getTenantId(), event.getAttributeId(), event.getAttributeKey());
        } catch (Exception e) {
            log.error("Failed to send AttributeDefinitionDeleted event to RabbitMQ: attributeId={}, error={}",
                    event.getAttributeId(), e.getMessage());
        }
    }
}
