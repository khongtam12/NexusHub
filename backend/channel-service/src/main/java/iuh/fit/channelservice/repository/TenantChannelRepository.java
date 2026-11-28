package iuh.fit.channelservice.repository;

import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import org.apache.commons.lang3.EnumUtils;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public interface TenantChannelRepository extends JpaRepository<TenantChannel, String> {
    List<TenantChannel> findByTenantId(String tenantId);
    List<TenantChannel> findByTenantIdAndDeletedAtIsNull(String tenantId);
    long countByTenantIdAndDeletedAtIsNull(String tenantId);
    List<TenantChannel> findByTenantIdAndIsActive(String tenantId, boolean isActive);
    List<TenantChannel> findByTenantIdAndChannelTypeAndDeletedAtIsNull(String tenantId, ChannelType channelType);
    Optional<TenantChannel> findFirstByTenantIdAndChannelTypeAndIsActiveTrue(String tenantId, ChannelType channelType);

    List<TenantChannel> findByChannelType(ChannelType channelType);

    /**
     * Tìm kênh (kể cả đã xoá mềm nhưng chưa bỏ dấu vân tay) đang giữ một danh tính,
     * ví dụ một bot Telegram. Cùng điều kiện với unique index
     * ux_tenant_channels_identity_fingerprint.
     */
    @Query(value = """
            SELECT * FROM tenant_channels
            WHERE channel_type = :channelType
              AND config ->> 'identityFingerprint' = :fingerprint
            LIMIT 1
            """, nativeQuery = true)
    Optional<TenantChannel> findFirstByIdentityFingerprint(@Param("channelType") String channelType,
            @Param("fingerprint") String fingerprint);

    @Query(value = """
            SELECT * FROM tenant_channels
            WHERE channel_type = 'FB_MESSENGER'
              AND deleted_at IS NULL
              AND config ->> 'pageId' = :pageId
            ORDER BY id DESC
            LIMIT 1
            """, nativeQuery = true)
    List<TenantChannel> findAllFacebookByPageId(@Param("pageId") String pageId);

    @Query(value = """
            SELECT * FROM tenant_channels
            WHERE channel_type = 'INSTAGRAM'
              AND deleted_at IS NULL
              AND config ->> 'igUserId' = :igUserId
            ORDER BY id DESC
            LIMIT 1
            """, nativeQuery = true)
    List<TenantChannel> findAllInstagramByIgUserId(@Param("igUserId") String igUserId);

    @Modifying
    @Transactional
    @Query(value = """
            UPDATE tenant_channels
            SET config = COALESCE(config, CAST('{}' AS jsonb))
                    || jsonb_build_object('lastInboundError', CAST(:reason AS text),
                                          'lastInboundErrorAt', CAST(:errorAt AS bigint))
            WHERE id = :id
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

    @Query(value = """
            SELECT tc.id AS "id",
                   tc.channel_type AS "channelType",
                   tc.display_name AS "displayName",
                   tc.is_active AS "active",
                   tc.deleted_at AS "deletedAt",
                   tc.config ->> 'lastInboundError' AS "lastInboundError",
                   CAST(tc.config ->> 'lastInboundErrorAt' AS bigint) AS "lastInboundErrorAt"
            FROM tenant_channels tc
            WHERE tc.tenant_id = :tenantId
            ORDER BY tc.deleted_at NULLS FIRST, tc.channel_type, tc.display_name
            """, nativeQuery = true)
    List<ChannelDiagnosticsView> findDiagnosticsByTenantId(@Param("tenantId") String tenantId);

    interface ChannelDiagnosticsView {
        String getId();

        String getChannelType();

        String getDisplayName();

        Boolean getActive();

        LocalDateTime getDeletedAt();

        String getLastInboundError();

        Long getLastInboundErrorAt();
    }
}
