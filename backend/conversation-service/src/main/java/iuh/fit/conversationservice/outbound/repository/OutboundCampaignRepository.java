package iuh.fit.conversationservice.outbound.repository;

import iuh.fit.conversationservice.outbound.model.CampaignChannel;
import iuh.fit.conversationservice.outbound.model.CampaignStatus;
import iuh.fit.conversationservice.outbound.model.OutboundCampaign;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface OutboundCampaignRepository extends JpaRepository<OutboundCampaign, String> {

    Optional<OutboundCampaign> findByIdAndTenantId(String id, String tenantId);

    @Query("SELECT c FROM OutboundCampaign c WHERE c.tenantId = :tenantId AND (:status IS NULL OR c.status = :status) AND (:channel IS NULL OR c.channel = :channel) ORDER BY c.createdAt DESC")
    Page<OutboundCampaign> search(@Param("tenantId") String tenantId, @Param("status") CampaignStatus status,
            @Param("channel") CampaignChannel channel, Pageable pageable);

    boolean existsByTenantIdAndNameIgnoreCase(String tenantId, String name);

    boolean existsByTenantIdAndNameIgnoreCaseAndIdNot(String tenantId, String name, String id);

    @Query("SELECT c.id FROM OutboundCampaign c WHERE c.status = iuh.fit.conversationservice.outbound.model.CampaignStatus.SCHEDULED AND c.scheduledAt <= :now ORDER BY c.scheduledAt")
    List<String> findDueIds(@Param("now") Instant now, Pageable pageable);

    @Query("SELECT c.id FROM OutboundCampaign c WHERE c.status = iuh.fit.conversationservice.outbound.model.CampaignStatus.SENDING ORDER BY c.startedAt")
    List<String> findSendingIds();

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OutboundCampaign c SET c.status = iuh.fit.conversationservice.outbound.model.CampaignStatus.SENDING, c.startedAt = :now, c.updatedAt = :now, c.version = c.version + 1 WHERE c.id = :id AND c.status = iuh.fit.conversationservice.outbound.model.CampaignStatus.SCHEDULED AND c.scheduledAt <= :now")
    int claimDue(@Param("id") String id, @Param("now") Instant now);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OutboundCampaign c SET c.status = iuh.fit.conversationservice.outbound.model.CampaignStatus.PAUSED, c.updatedAt = :now, c.version = c.version + 1 WHERE c.tenantId = :tenantId AND (c.status = iuh.fit.conversationservice.outbound.model.CampaignStatus.SCHEDULED OR c.status = iuh.fit.conversationservice.outbound.model.CampaignStatus.SENDING)")
    int pauseScheduledByTenantId(@Param("tenantId") String tenantId, @Param("now") Instant now);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OutboundCampaign c SET c.status = iuh.fit.conversationservice.outbound.model.CampaignStatus.PAUSED, c.updatedAt = :now, c.version = c.version + 1 WHERE c.id = :id AND (c.status = iuh.fit.conversationservice.outbound.model.CampaignStatus.SCHEDULED OR c.status = iuh.fit.conversationservice.outbound.model.CampaignStatus.SENDING)")
    int pauseById(@Param("id") String id, @Param("now") Instant now);
}
