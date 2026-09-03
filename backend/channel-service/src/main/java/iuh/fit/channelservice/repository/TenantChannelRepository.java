package iuh.fit.channelservice.repository;

import io.micrometer.common.KeyValues;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public interface TenantChannelRepository extends JpaRepository<TenantChannel, String> {
    List<TenantChannel> findByTenantId(String tenantId);
    List<TenantChannel> findByTenantIdAndIsActive(String tenantId, boolean isActive);
    Optional<TenantChannel> findFirstByTenantIdAndChannelTypeAndIsActiveTrue(String tenantId, ChannelType channelType);

    TenantChannel findByActiveAndConfigContaining(boolean active, Map<String, Object> config);

    List<TenantChannel> findByDeletedAtBefore(LocalDateTime deletedAtBefore);


    List<TenantChannel>  findByTenantIdAndChannelTypeAndIsActiveTrueAndDeletedAtIsNull(String tenantId, ChannelType channelType);
}
