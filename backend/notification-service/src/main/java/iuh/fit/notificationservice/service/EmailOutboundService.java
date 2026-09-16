package iuh.fit.notificationservice.service;

import iuh.fit.notificationservice.email.dto.OutboundEmailRequest;
import iuh.fit.notificationservice.email.dto.SendEmailResult;
import iuh.fit.notificationservice.email.dto.SendTestEmailRequest;
import iuh.fit.notificationservice.email.outbound.EmailOutboundAdapter;
import iuh.fit.notificationservice.model.MailboxConnection;
import iuh.fit.notificationservice.repository.MailboxConnectionRepository;
import iuh.fit.notificationservice.email.outbound.MailProviderResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailOutboundService {
    private final MailboxConnectionRepository mailboxConnectionRepository;
    private final List<EmailOutboundAdapter> adapters;
    private final EmailSentEventPublisher emailSentEventPublisher;

    public SendEmailResult send(
            SendTestEmailRequest request
    )
    {
        MailboxConnection connection=mailboxConnectionRepository.findById(request.getMailboxConnectionId()).orElseThrow(
                () -> new IllegalArgumentException("Mailbox connection not found")
        );
        String requestTenantId = normalizeTenantId(request.getTenantId());
        String connectionTenantId = normalizeTenantId(connection.getTenantId());

        log.info(
                "[EMAIL_OUTBOUND] mailboxConnectionId={} requestTenantId={} connectionTenantId={} mailboxEmail={} provider={} outboundProvider={}",
                connection.getId(),
                requestTenantId,
                connectionTenantId,
                connection.getMailboxEmail(),
                connection.getProvider(),
                connection.getOutboundProvider()
        );

        if (!requestTenantId.equals(connectionTenantId)) {
            throw new IllegalArgumentException("Tenant id mismatch");
        }
        if (!"CONNECTED".equalsIgnoreCase(connection.getStatus())){
            throw new IllegalArgumentException("Mailbox is not connected");
        }
        if (!Boolean.TRUE.equals(connection.getChannelActive())) {
            throw new IllegalArgumentException("Email channel is inactive");
        }
        String configuredProvider = connection.getOutboundProvider();
        final String provider = configuredProvider == null
                || configuredProvider.isBlank()
                ? MailProviderResolver.resolveOutboundProvider(
                    connection.getInboundProvider() != null
                            ? connection.getInboundProvider()
                            : connection.getProvider()
                )
                : configuredProvider;
        EmailOutboundAdapter adapter=adapters.stream().filter(item->item.supports(provider))
                .findFirst().orElseThrow(()->new IllegalArgumentException("Outbound adapter not found"));

        OutboundEmailRequest outbound =
                OutboundEmailRequest.builder()
                        .mailboxConnectionId(
                                connection.getId()
                        )
                        .tenantId(
                                requestTenantId
                        )
                        .to(request.getTo())
                        .subject(request.getSubject())
                        .textBody(request.getTextBody())
                        .htmlBody(request.getHtmlBody())
                        .build();
       return  adapter.send(connection,outbound);





    }

    private String normalizeTenantId(String value) {
        return value == null
                ? ""
                : value.trim().toLowerCase(Locale.ROOT);
    }
}
