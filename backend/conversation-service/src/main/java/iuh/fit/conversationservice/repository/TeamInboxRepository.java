package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.TeamInbox;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TeamInboxRepository extends JpaRepository<TeamInbox, String> {
    List<TeamInbox> findByTenantIdAndIsArchivedFalse(String tenantId);
    Optional<TeamInbox> findByTenantIdAndIsDefaultTrue(String tenantId);
}
