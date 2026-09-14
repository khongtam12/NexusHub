package iuh.fit.conversationservice.listener;

import iuh.fit.conversationservice.dto.event.EmailSentEvent;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.repository.ConversationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class EmailSentListener {
        private final ConversationRepository conversationRepository;
        private final MessageSavePublisher publisher;

        @RabbitListener(queues = "email.sent")
        public void handle(EmailSentEvent event) {
                Conversation conversation = conversationRepository
                                .findById(event.getConversationId())
                                .orElseThrow(() -> new IllegalArgumentException(
                                                "Conversation not found: "
                                                                + event.getConversationId()));
                if (!conversation.getTenantId().equals(event.getTenantId())) {
                        throw new IllegalArgumentException("Tenant mismatch");
                }
                publisher.publish(event);
                log.info(
                                "[EMAIL_SENT] Save event published conversationId={} messageId={}",
                                event.getConversationId(),
                                event.getProviderMessageId());

        }
}
