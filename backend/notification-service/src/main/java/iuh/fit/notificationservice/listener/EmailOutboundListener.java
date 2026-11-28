package iuh.fit.notificationservice.listener;

import iuh.fit.notificationservice.config.RabbitMQConfig;
import iuh.fit.notificationservice.dto.event.EmailOutboundEvent;
import iuh.fit.notificationservice.email.dto.OutboundEmailRequest;
import iuh.fit.notificationservice.email.dto.SendEmailResult;
import iuh.fit.notificationservice.email.outbound.EmailOutboundAdapter;
import iuh.fit.notificationservice.email.outbound.MailProviderResolver;
import iuh.fit.notificationservice.model.MailboxConnection;
import iuh.fit.notificationservice.repository.MailboxConnectionRepository;
import iuh.fit.notificationservice.service.EmailSentEventPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class EmailOutboundListener {
    private static final String AUTO_REPLY_SENDER_ID = "system:auto-reply";

    private final MailboxConnectionRepository
            mailboxConnectionRepository;
    private final EmailSentEventPublisher emailSentEventPublisher;
    private final List<EmailOutboundAdapter> adapters;

    @RabbitListener(queues = "email.outbound", containerFactory = RabbitMQConfig.EMAIL_OUTBOUND_LISTENER_FACTORY)
    public void handle(EmailOutboundEvent event) {

        MailboxConnection connection =
                mailboxConnectionRepository
                        .findById(
                                event.getMailboxConnectionId()
                        )
                        .orElseThrow(() ->
                                new IllegalArgumentException(
                                        "Mailbox connection not found"
                                )
                        );

        if (!event.getTenantId().equals(
                connection.getTenantId()
        )) {
            throw new IllegalArgumentException(
                    "Tenant id mismatch"
            );
        }

        if (event.getMailboxEmail() != null
                && !event.getMailboxEmail().isBlank()
                && !event.getMailboxEmail().equalsIgnoreCase(connection.getMailboxEmail())) {
            throw new IllegalArgumentException("Mailbox email mismatch");
        }

        if (!"CONNECTED".equalsIgnoreCase(
                connection.getStatus()
        )) {
            throw new IllegalStateException(
                    "Mailbox is not connected"
            );
        }

        if (!Boolean.TRUE.equals(connection.getChannelActive())) {
            throw new IllegalStateException(
                    "Email channel is inactive"
            );
        }

        log.info("[EMAIL_OUTBOUND] Resolving provider eventId={} mailboxConnectionId={} " +
                        "eventTenantId={} connectionTenantId={} provider={} inboundProvider={} " +
                        "outboundProvider={} mailboxEmail={} channelId={}",
                event.getEventId(),
                event.getMailboxConnectionId(),
                event.getTenantId(),
                connection.getTenantId(),
                connection.getProvider(),
                connection.getInboundProvider(),
                connection.getOutboundProvider(),
                connection.getMailboxEmail(),
                connection.getChannelId());

        String configuredProvider =
                connection.getOutboundProvider();

        final String provider =
                configuredProvider == null
                        || configuredProvider.isBlank()
                        ? MailProviderResolver.resolveOutboundProvider(
                                connection.getInboundProvider() != null
                                        ? connection.getInboundProvider()
                                        : connection.getProvider()
                        )
                        : MailProviderResolver
                                .canonicalizeOutboundProvider(
                                        configuredProvider
                                );

        if ("GMAIL_API".equalsIgnoreCase(provider)) {
            log.warn(
                    "[EMAIL_OUTBOUND] Gmail API outbound is disabled. eventId={}",
                    event.getEventId()
            );

            throw new AmqpRejectAndDontRequeueException(
                    "GMAIL_API outbound is temporarily disabled"
            );
        }
        EmailOutboundAdapter adapter =
                adapters.stream()
                        .filter(item ->
                                item.supports(provider)
                        )
                        .findFirst()
                        .orElseThrow(() ->
                                new IllegalStateException(
                                        "Outbound adapter not found: "
                                                + provider
                                ));

        OutboundEmailRequest request =
                OutboundEmailRequest.builder()
                        .mailboxConnectionId(
                                event.getMailboxConnectionId()
                        )
                        .tenantId(event.getTenantId())
                        .conversationId(event.getConversationId())
                        .to(event.getTo())
                        .cc(event.getCc())
                        .bcc(event.getBcc())
                        .subject(event.getSubject())
                        .textBody(event.getTextBody())
                        .htmlBody(event.getHtmlBody())
                        .inReplyTo(event.getInReplyTo())
                        .references(event.getReferences())
                        .attachments(event.getAttachments())
                        .autoSubmitted(AUTO_REPLY_SENDER_ID.equals(event.getSenderId()))
                        .build();

        log.info(
                "[EMAIL_OUTBOUND] Preparing message eventId={} attachmentCount={}",
                event.getEventId(),
                event.getAttachments() == null ? 0 : event.getAttachments().size()
        );

        SendEmailResult result =
                adapter.send(connection, request);

        if (!result.isSuccess()) {
            log.error(
                    "[EMAIL_OUTBOUND] Send failed eventId={} error={}",
                    event.getEventId(),
                    result.getErrorMessage()
            );

            throw new IllegalStateException(
                    result.getErrorMessage()
            );
        }
        emailSentEventPublisher.publish(event,connection,result,provider);

        log.info(
                "[EMAIL_OUTBOUND] Sent successfully eventId={} from={} to={}",
                event.getEventId(),
                connection.getMailboxEmail(),
                event.getTo()
        );
    }
}
