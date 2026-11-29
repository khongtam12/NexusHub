package iuh.fit.conversationservice.outbound.repository;

import iuh.fit.conversationservice.outbound.model.OutboundCampaignRecipient;
import iuh.fit.conversationservice.outbound.model.RecipientFailureReason;
import iuh.fit.conversationservice.outbound.model.RecipientStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface OutboundCampaignRecipientRepository extends JpaRepository<OutboundCampaignRecipient, String> {

    interface StatusCount {
        String getCampaignId();

        RecipientStatus getStatus();

        long getTotal();
    }

    boolean existsByCampaign_Id(String campaignId);

    @Query("SELECT r.id FROM OutboundCampaignRecipient r WHERE r.campaign.id = :campaignId AND r.status = iuh.fit.conversationservice.outbound.model.RecipientStatus.PENDING ORDER BY r.id")
    List<String> findPendingIds(@Param("campaignId") String campaignId, Pageable pageable);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OutboundCampaignRecipient r SET r.status = iuh.fit.conversationservice.outbound.model.RecipientStatus.DISPATCHED, r.dispatchedAt = :now WHERE r.id = :id AND r.status = iuh.fit.conversationservice.outbound.model.RecipientStatus.PENDING")
    int claimPending(@Param("id") String id, @Param("now") Instant now);

    @Query("SELECT r.campaign.id AS campaignId, r.status AS status, COUNT(r) AS total FROM OutboundCampaignRecipient r WHERE r.campaign.id IN :campaignIds GROUP BY r.campaign.id, r.status")
    List<StatusCount> countByStatus(@Param("campaignIds") Collection<String> campaignIds);

    @Query("SELECT r.campaign.id AS campaignId, COUNT(r) AS total FROM OutboundCampaignRecipient r WHERE r.campaign.id IN :campaignIds AND r.repliedAt IS NOT NULL GROUP BY r.campaign.id")
    List<ReplyCount> countReplied(@Param("campaignIds") Collection<String> campaignIds);

    interface ReplyCount {
        String getCampaignId();

        long getTotal();
    }

    Page<OutboundCampaignRecipient> findByCampaign_IdOrderByContactNameAsc(String campaignId, Pageable pageable);

    List<OutboundCampaignRecipient> findByCampaign_IdOrderByContactNameAscIdAsc(String campaignId);

    Page<OutboundCampaignRecipient> findByCampaign_IdAndStatusOrderByContactNameAsc(String campaignId,
            RecipientStatus status, Pageable pageable);

    Optional<OutboundCampaignRecipient> findByUnsubscribeToken(String unsubscribeToken);

    Optional<OutboundCampaignRecipient> findFirstByConversationIdOrderByDispatchedAtDesc(String conversationId);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OutboundCampaignRecipient r SET r.status = iuh.fit.conversationservice.outbound.model.RecipientStatus.SENT, r.sentAt = :now WHERE r.id = :id AND r.status = iuh.fit.conversationservice.outbound.model.RecipientStatus.DISPATCHED")
    int markSentIfDispatched(@Param("id") String id, @Param("now") Instant now);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OutboundCampaignRecipient r SET r.status = iuh.fit.conversationservice.outbound.model.RecipientStatus.FAILED, r.error = :error, r.failureReason = :reason WHERE r.id = :id AND r.status = iuh.fit.conversationservice.outbound.model.RecipientStatus.DISPATCHED")
    int markFailedIfDispatched(@Param("id") String id, @Param("error") String error,
            @Param("reason") RecipientFailureReason reason);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OutboundCampaignRecipient r SET r.conversationId = NULL WHERE r.id = :id")
    int detachConversation(@Param("id") String id);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OutboundCampaignRecipient r SET r.status = iuh.fit.conversationservice.outbound.model.RecipientStatus.SENT, r.sentAt = :now WHERE r.conversationId = :conversationId AND r.status = iuh.fit.conversationservice.outbound.model.RecipientStatus.DISPATCHED")
    int markSentByConversation(@Param("conversationId") String conversationId, @Param("now") Instant now);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OutboundCampaignRecipient r SET r.status = iuh.fit.conversationservice.outbound.model.RecipientStatus.FAILED, r.error = :error, r.failureReason = :reason WHERE r.conversationId = :conversationId AND r.campaign.id = :campaignId AND r.status = iuh.fit.conversationservice.outbound.model.RecipientStatus.DISPATCHED")
    int markFailedByConversation(@Param("conversationId") String conversationId,
            @Param("campaignId") String campaignId, @Param("error") String error,
            @Param("reason") RecipientFailureReason reason);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OutboundCampaignRecipient r SET r.status = iuh.fit.conversationservice.outbound.model.RecipientStatus.FAILED, r.error = :error, r.failureReason = :reason WHERE r.conversationId = :conversationId AND r.campaign.id = :campaignId AND r.repliedAt IS NULL AND r.status IN (iuh.fit.conversationservice.outbound.model.RecipientStatus.SENT, iuh.fit.conversationservice.outbound.model.RecipientStatus.DISPATCHED)")
    int markDeliveryFailed(@Param("conversationId") String conversationId, @Param("campaignId") String campaignId,
            @Param("error") String error, @Param("reason") RecipientFailureReason reason);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OutboundCampaignRecipient r SET r.repliedAt = :now WHERE r.conversationId = :conversationId AND r.repliedAt IS NULL AND r.status IN (iuh.fit.conversationservice.outbound.model.RecipientStatus.DISPATCHED, iuh.fit.conversationservice.outbound.model.RecipientStatus.SENT)")
    int markReplied(@Param("conversationId") String conversationId, @Param("now") Instant now);
}
