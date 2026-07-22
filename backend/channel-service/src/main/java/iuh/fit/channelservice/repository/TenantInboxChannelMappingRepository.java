package iuh.fit.channelservice.repository;

import iuh.fit.channelservice.model.TenantInboxChannelMapping;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface TenantInboxChannelMappingRepository extends JpaRepository<TenantInboxChannelMapping, String> {
    List<TenantInboxChannelMapping> findByTenantId(String tenantId);
    List<TenantInboxChannelMapping> findByInboxId(String inboxId);
    Optional<TenantInboxChannelMapping> findByChannelId(String channelId);
    void deleteByInboxIdAndChannelId(String inboxId, String channelId);
}
