package iuh.fit.conversationservice.listener;

import iuh.fit.conversationservice.dto.event.EmailOutboundMessageSaveEvent;
import iuh.fit.conversationservice.dto.event.EmailSentEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MessageSavePublisher {

    private final RabbitTemplate rabbitTemplate;

    public void publish(EmailSentEvent event, String senderName) {
        EmailOutboundMessageSaveEvent message =
                EmailOutboundMessageSaveEvent.builder()
                        .eventId(event.getEventId())
                        .tenantId(event.getTenantId())
                        .conversationId(event.getConversationId())
                        .senderId(event.getSenderId())
                        .providerMessageId(
                                event.getProviderMessageId()
                        )
                        .mailboxConnectionId(
                                event.getMailboxConnectionId()
                        )
                        .mailboxEmail(event.getMailboxEmail())
                        .subject(event.getSubject())
                        .textBody(event.getTextBody())
                        .htmlBody(event.getHtmlBody())
                        .inReplyTo(event.getInReplyTo())
                        .references(event.getReferences())
                        .replyToMessageId(event.getReplyToMessageId())
                        .attachments(event.getAttachments())
                        .sentAt(event.getSentAt())
                        .senderType("AGENT")
                        .senderName(senderName)
                        .build();

        rabbitTemplate.convertAndSend(
                "message:email-outbound-save-topic",
                message
        );
    }
}
