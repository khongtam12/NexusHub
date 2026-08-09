package iuh.fit.contactservice.event;

import iuh.fit.contactservice.config.RabbitMQConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Chi publish ContactMergedEvent len RabbitMQ SAU KHI transaction merge da
 * commit thanh cong (AFTER_COMMIT). Neu publish ngay trong luc transaction
 * dang chay (nhu pattern cua InvitationService) va sau do transaction bi
 * rollback, message van da gui di khong the thu hoi - conversation-service
 * se reassign contactId cho 1 cuoc merge chua tung that su xay ra trong DB.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ContactMergedEventPublisher {

    private final RabbitTemplate rabbitTemplate;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onContactMerged(ContactMergedEvent event) {
        try {
            rabbitTemplate.convertAndSend(RabbitMQConfig.CONTACT_MERGED_QUEUE, event);
            log.info("Sent ContactMerged event to RabbitMQ: oldContactId={}, newContactId={}",
                    event.getOldContactId(), event.getNewContactId());
        } catch (Exception e) {
            log.error("Failed to send ContactMerged event to RabbitMQ: oldContactId={}, newContactId={}, error={}",
                    event.getOldContactId(), event.getNewContactId(), e.getMessage());
        }
    }
}
