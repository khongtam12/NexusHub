// backend/notification-service/src/main/java/iuh/fit/notificationservice/email/GraphEmailInboundAdapter.java
package iuh.fit.notificationservice.email.Inbound;

import iuh.fit.notificationservice.dto.event.EmailInboundEvent;
import iuh.fit.notificationservice.model.MailboxConnection;
import iuh.fit.notificationservice.service.EmailEventPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
@ConditionalOnProperty(name = "email.inbound.graph.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class GraphEmailInboundAdapter implements MailboxInboundAdapter {

    private final EmailEventPublisher publisher;

    @Override
    public boolean supports(String provider) {
        return "MICROSOFT_GRAPH".equalsIgnoreCase(provider);
    }

    @Override
    public void sync(MailboxConnection connection) {

    }

    private void publishSample(MailboxConnection connection) {
        EmailInboundEvent event = EmailInboundEvent.builder()
                .provider("MICROSOFT_GRAPH")
                .tenantId(connection.getTenantId())
                .channelId(connection.getChannelId())
                .mailboxConnectionId(connection.getId())
                .mailboxEmail(connection.getMailboxEmail())
                .from("Support <support@example.com>")
                .fromAddress("support@example.com")
                .to(connection.getMailboxEmail())
                .subject("New mail")
                .textBody("Hello")
                .messageId("<sample@graph>")
                .threadId("graph-thread-id")
                .receivedAt(Instant.now())
                .adapterSource("GRAPH")
                .build();

        publisher.publishInboundEvent(event);
    }
}
