package iuh.fit.channelservice.repository;

import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Optional;

@Repository
public interface TenantChannelRepository extends JpaRepository<TenantChannel, String> {
    List<TenantChannel> findByTenantId(String tenantId);
    List<TenantChannel> findByTenantIdAndIsActive(String tenantId, boolean isActive);
    Optional<TenantChannel> findFirstByTenantIdAndChannelTypeAndIsActiveTrue(String tenantId, ChannelType channelType);

    List<TenantChannel> findByChannelType(ChannelType channelType);

    Optional<TenantChannel> findFirstByBotTokenFingerprint(String botTokenFingerprint);

    @Modifying
    @Transactional
    @Query(value = """
            UPDATE tenant_channels
            SET config = COALESCE(config, CAST('{}' AS jsonb))
                    || jsonb_build_object('lastInboundError', CAST(:reason AS text),
                                          'lastInboundErrorAt', CAST(:errorAt AS bigint))
            WHERE id = :id AND channel_type = 'TELEGRAM'
            """, nativeQuery = true)
    int recordInboundError(@Param("id") String id,
            @Param("reason") String reason,
            @Param("errorAt") long errorAt);

    @Modifying
    @Transactional
    @Query(value = """
            UPDATE tenant_channels
            SET config = config - 'lastInboundError' - 'lastInboundErrorAt'
            WHERE id = :id
              AND (config ->> 'lastInboundError' IS NOT NULL OR config ->> 'lastInboundErrorAt' IS NOT NULL)
            """, nativeQuery = true)
    int clearInboundError(@Param("id") String id);
}
