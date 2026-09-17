package iuh.fit.channelservice.repository;

import iuh.fit.channelservice.entity.TenantChannelSetting;
import iuh.fit.channelservice.model.ChannelType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TenantChannelSettingRepository
        extends JpaRepository<TenantChannelSetting, String> {

    Optional<TenantChannelSetting> findByTenantIdAndChannelType(
            String tenantId,
            ChannelType channelType
    );
}
