package iuh.fit.notificationservice.service;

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
}
