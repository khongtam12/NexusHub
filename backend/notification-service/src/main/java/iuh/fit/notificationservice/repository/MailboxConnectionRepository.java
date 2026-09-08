package iuh.fit.notificationservice.repository;

import iuh.fit.notificationservice.model.MailboxConnection;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface MailboxConnectionRepository extends MongoRepository<MailboxConnection, String> {
    List<MailboxConnection> findByTenantId(String tenantId);
    List<MailboxConnection> findByTenantIdAndStatus(String tenantId, String status);
    Optional<MailboxConnection> findByTenantIdAndProviderAndMailboxEmail(String tenantId, String provider, String mailboxEmail);
    Optional<MailboxConnection> findByTenantIdAndProviderAndOauthProviderAccountId(String tenantId, String provider, String oauthProviderAccountId);



}
