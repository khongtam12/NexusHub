package iuh.fit.channelservice.repository;

import iuh.fit.channelservice.model.TenantInbox;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface TenantInboxRepository extends JpaRepository<TenantInbox, String> {
    List<TenantInbox> findByTenantId(String tenantId);
    List<TenantInbox> findByTenantIdAndIsArchived(String tenantId, boolean isArchived);
    Optional<TenantInbox> findByTenantIdAndIsDefault(String tenantId, boolean isDefault);
}
