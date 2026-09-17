package iuh.fit.channelservice.repository;

import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import org.apache.commons.lang3.EnumUtils;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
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
    List<TenantChannel> findByTenantIdAndChannelTypeAndDeletedAtIsNull(String tenantId, ChannelType channelType);
    Optional<TenantChannel> findFirstByTenantIdAndChannelTypeAndIsActiveTrue(String tenantId, ChannelType channelType);

    TenantChannel findByActiveAndConfigContaining(boolean active, Map<String, Object> config);

    List<TenantChannel> findByDeletedAtBefore(LocalDateTime deletedAtBefore);

    @Query(value = """
            SELECT EXISTS (
                SELECT 1
                FROM tenant_channels tc
                WHERE tc.channel_type = 'EMAIL'
                  AND tc.is_active = true
                  AND tc.deleted_at IS NULL
                  AND lower(COALESCE(
                        NULLIF(trim(tc.config ->> 'mailboxEmail'), ''),
                        NULLIF(trim(tc.config ->> 'email'), '')
                      )) = lower(trim(:mailboxEmail))
                  AND (:excludeChannelId IS NULL OR tc.id::text <> :excludeChannelId)
            )
            """, nativeQuery = true)
    boolean existsActiveEmailChannelByMailboxEmail(
            @Param("mailboxEmail") String mailboxEmail,
            @Param("excludeChannelId") String excludeChannelId
    );

    @Query(value = """
            SELECT EXISTS (
                SELECT 1
                FROM tenant_channels tc
                WHERE tc.channel_type = 'EMAIL'
                  AND tc.deleted_at IS NULL
                  AND lower(COALESCE(
                        NULLIF(trim(tc.config ->> 'mailboxEmail'), ''),
                        NULLIF(trim(tc.config ->> 'email'), '')
                      )) = lower(trim(:mailboxEmail))
                  AND (:excludeChannelId IS NULL OR tc.id::text <> :excludeChannelId)
            )
            """, nativeQuery = true)
    boolean existsEmailChannelByMailboxEmail(
            @Param("mailboxEmail") String mailboxEmail,
            @Param("excludeChannelId") String excludeChannelId
    );


    List<TenantChannel> findByTenantIdAndChannelTypeAndIsActiveTrueAndDeletedAtIsNull(String tenantId, ChannelType channelType, LocalDateTime deletedAt);
}
