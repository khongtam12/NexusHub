package iuh.fit.notificationservice.repository;

import iuh.fit.notificationservice.model.MailboxConnection;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface MailboxConnectionRepository extends MongoRepository<MailboxConnection, String> {
    List<MailboxConnection> findByTenantId(String tenantId);

    List<MailboxConnection> findByTenantIdAndStatus(String tenantId, String status);

    List<MailboxConnection> findByProviderAndStatus(String provider, String status);

    Optional<MailboxConnection> findByTenantIdAndProviderAndMailboxEmail(
            String tenantId,
            String provider,
            String mailboxEmail
    );

    Optional<MailboxConnection> findByTenantIdAndProviderAndOauthProviderAccountId(
            String tenantId,
            String provider,
            String oauthProviderAccountId
    );

    List<MailboxConnection> findByStatus(String status);

    List<MailboxConnection> findByStatusAndChannelActive(String status, Boolean channelActive);

    Optional<MailboxConnection> findByChannelId(String channelId);

    List<MailboxConnection> findByProviderAndMailboxEmailAndStatusAndChannelActive(
            String provider,
            String mailboxEmail,
            String status,
            Boolean channelActive
    );

    List<MailboxConnection> findByTenantIdAndProviderAndMailboxEmailAndStatusAndChannelActive(
            String tenantId,
            String provider,
            String mailboxEmail,
            String status,
            Boolean channelActive
    );
    Optional<MailboxConnection>
    findFirstByMailboxEmailIgnoreCaseAndStatusOrderByCreatedAtAsc(
            String mailboxEmail,
            String status
    );

    List<MailboxConnection>
    findByMailboxEmailIgnoreCaseAndStatus(
            String mailboxEmail,
            String status
    );

    MailboxConnection findByMailboxEmailAndStatusAndChannelActiveAndChannelId(String mailboxEmail, String status, Boolean channelActive, String channelId);

    Optional<MailboxConnection> findByTenantIdAndMailboxEmailIgnoreCaseAndStatusAndChannelActiveAndChannelId(
            String tenantId,
            String mailboxEmail,
            String status,
            Boolean channelActive,
            String channelId
    );

    Optional<MailboxConnection> findFirstByTenantIdAndProviderAndMailboxEmailIgnoreCaseOrderByCreatedAtAsc(
            String tenantId,
            String provider,
            String mailboxEmail
    );

    Optional<MailboxConnection> findByIdAndTenantIdAndStatusAndChannelActive(
            String id,
            String tenantId,
            String status,
            Boolean channelActive
    );
}
