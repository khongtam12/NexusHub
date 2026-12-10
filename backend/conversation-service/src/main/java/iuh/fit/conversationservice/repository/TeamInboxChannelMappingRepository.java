package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.TeamInboxChannelMapping;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TeamInboxChannelMappingRepository extends JpaRepository<TeamInboxChannelMapping, String> {
    List<TeamInboxChannelMapping> findByInboxId(String inboxId);
    Optional<TeamInboxChannelMapping> findByChannelId(String channelId);
    List<TeamInboxChannelMapping> findByTenantIdAndChannelIdOrderByCreatedAtDescIdAsc(String tenantId, String channelId);
    void deleteByInboxIdAndChannelId(String inboxId, String channelId);
}
