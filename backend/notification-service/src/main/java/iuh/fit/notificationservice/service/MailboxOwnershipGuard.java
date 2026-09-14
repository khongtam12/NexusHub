package iuh.fit.notificationservice.service;

import iuh.fit.notificationservice.dto.response.MailboxResponse;
import iuh.fit.notificationservice.exception.MailboxOwnershipConflictException;
import iuh.fit.notificationservice.model.MailboxConnection;
import iuh.fit.notificationservice.repository.MailboxConnectionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MailboxOwnershipGuard {

    private final MailboxConnectionRepository mailboxConnectionRepository;

    public void assertCanActivate(
            String tenantId,
            String channelId,
            String provider,
            String mailboxEmail
    ) {
        if (tenantId == null || tenantId.isBlank()
                || provider == null || provider.isBlank()
                || mailboxEmail == null || mailboxEmail.isBlank()) {
            throw new IllegalArgumentException("tenantId, provider, and mailboxEmail are required");
        }

        List<MailboxConnection> activeConnections =
                mailboxConnectionRepository.findByProviderAndMailboxEmailAndStatusAndChannelActive(
                        provider,
                        mailboxEmail,
                        "CONNECTED",
                        true
                );

        for (MailboxConnection existing : activeConnections) {
            boolean sameTenant = tenantId.equals(existing.getTenantId());
            boolean sameChannel = channelId != null && channelId.equals(existing.getChannelId());

            if (sameTenant && sameChannel) {
                continue;
            }

            if (sameTenant) {
                throw new MailboxOwnershipConflictException(
                        "Mailbox email is already active in another channel of this tenant"
                );
            }

            throw new MailboxOwnershipConflictException(
                    "Mailbox email is already active in another tenant"
            );
        }
    }
    public MailboxResponse findMailBoxByTenantIdAndChannelIdAndMail(
            String tenantId,
            String channelId,
            String mailboxEmail
    ) {
        if (tenantId == null || tenantId.isBlank()
                || mailboxEmail == null || mailboxEmail.isBlank()) {
            throw new IllegalArgumentException("tenantId and mailboxEmail are required");
        }

        MailboxConnection activeConnection =
                mailboxConnectionRepository
                        .findByTenantIdAndMailboxEmailIgnoreCaseAndStatusAndChannelActiveAndChannelId(
                                tenantId.trim(),
                                mailboxEmail.trim(),
                                "CONNECTED",
                                true,
                                channelId
                        )
                        .orElseThrow(() -> new IllegalArgumentException(
                                "Connected mailbox not found for tenant, channel, and mailbox email"
                        ));
        return MailboxResponse.builder()
                .id(activeConnection.getId())
                .tenantId(activeConnection.getTenantId())
                .provider(activeConnection.getProvider())
                .channelId(activeConnection.getChannelId())
                .mailboxEmail(activeConnection.getMailboxEmail())
                .status(activeConnection.getStatus())
                .displayName(activeConnection.getDisplayName())
                .channelActive(activeConnection.getChannelActive())
                .build();


    }

    public MailboxResponse findMailboxById(String tenantId, String mailboxConnectionId) {
        if (tenantId == null || tenantId.isBlank()
                || mailboxConnectionId == null || mailboxConnectionId.isBlank()) {
            throw new IllegalArgumentException("tenantId and mailboxConnectionId are required");
        }

        MailboxConnection connection = mailboxConnectionRepository
                .findByIdAndTenantIdAndStatusAndChannelActive(
                        mailboxConnectionId,
                        tenantId.trim(),
                        "CONNECTED",
                        true
                )
                .orElseThrow(() -> new IllegalArgumentException(
                        "Connected mailbox not found or email channel is inactive"
                ));

        return MailboxResponse.builder()
                .id(connection.getId())
                .tenantId(connection.getTenantId())
                .provider(connection.getProvider())
                .mailboxEmail(connection.getMailboxEmail())
                .displayName(connection.getDisplayName())
                .status(connection.getStatus())
                .channelId(connection.getChannelId())
                .channelActive(connection.getChannelActive())
                .build();
    }
}
