package iuh.fit.notificationservice.service;

import iuh.fit.notificationservice.dto.event.EmailOutboundEvent;
import iuh.fit.notificationservice.dto.event.EmailSentEvent;
import iuh.fit.notificationservice.email.dto.SendEmailResult;
import iuh.fit.notificationservice.model.MailboxConnection;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailSentEventPublisher {
    private final RabbitTemplate rabbitTemplate;


    public void publish(
            EmailOutboundEvent outboundEvent,
            MailboxConnection connection,
            SendEmailResult result,
            String provider
    ) {

        EmailSentEvent event =
                EmailSentEvent.builder()
                        .eventId(UUID.randomUUID().toString())
                        .outboundEventId(outboundEvent.getEventId())
                        .tenantId(outboundEvent.getTenantId())
                        .conversationId(outboundEvent.getConversationId())
                        .senderId(outboundEvent.getSenderId())
                        .mailboxConnectionId(
                                outboundEvent.getMailboxConnectionId()
                        )
                        .mailboxEmail(connection.getMailboxEmail())
                        .to(outboundEvent.getTo())
                        .cc(outboundEvent.getCc())
                        .bcc(outboundEvent.getBcc())
                        .subject(outboundEvent.getSubject())
                        .textBody(outboundEvent.getTextBody())
                        .htmlBody(outboundEvent.getHtmlBody())
                        .inReplyTo(outboundEvent.getInReplyTo())
                        .references(outboundEvent.getReferences())
                        .replyToMessageId(outboundEvent.getReplyToMessageId())
                        .attachments(outboundEvent.getAttachments())
                        .provider(provider)
                        .providerMessageId(result.getProviderMessageId())
                        .sentAt(Instant.now())
                        .build();

        rabbitTemplate.convertAndSend(
                "email.sent",
                event
        );


    }

}
