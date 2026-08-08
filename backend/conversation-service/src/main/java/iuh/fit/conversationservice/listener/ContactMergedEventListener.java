package iuh.fit.conversationservice.listener;

import iuh.fit.conversationservice.dto.event.ContactMergedEvent;
import iuh.fit.conversationservice.service.ConversationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * Lang nghe queue "contact.merged" do contact-service publish. Khong tu khai
 * bao lai Queue bean cho "contact.merged" - topology (bao gom dead-letter
 * exchange/queue) do contact-service khai bao duy nhat, tranh loi
 * PRECONDITION_FAILED neu 2 ben khai bao argument khac nhau.
 *
 * reassignContactId la thao tac idempotent (UPDATE ... WHERE contactId =
 * oldContactId), nen RabbitMQ redeliver (at-least-once) khong gay trung lap
 * hay sai lech du lieu.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ContactMergedEventListener {

    private final ConversationService conversationService;

    @RabbitListener(queues = "contact.merged")
    public void handleContactMerged(ContactMergedEvent event) {
        int updated = conversationService.reassignContactId(event.getOldContactId(), event.getNewContactId());
        log.info("Reassigned {} conversation(s) from contactId={} to contactId={}",
                updated, event.getOldContactId(), event.getNewContactId());
    }
}
