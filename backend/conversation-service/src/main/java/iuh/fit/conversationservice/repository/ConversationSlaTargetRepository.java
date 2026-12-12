package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.ConversationSlaTarget;
import iuh.fit.conversationservice.model.SlaTargetStatus;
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

public interface ConversationSlaTargetRepository extends JpaRepository<ConversationSlaTarget, String> {

    @Query("select t from ConversationSlaTarget t where t.sla.conversationId = ?1 order by t.startedAt")
    List<ConversationSlaTarget> findByConversationIdOrderByStartedAtAsc(String conversationId);

    /** Mục tiêu đang chạy đã quá hạn, cũ nhất trước (job đánh dấu trễ hạn xử lý theo lô). */
    List<ConversationSlaTarget> findTop500ByStatusAndDueAtLessThanEqualOrderByDueAtAsc(SlaTargetStatus status,
                                                                                    Instant now);

    /** Mục tiêu chưa kết thúc (đang chạy, hoặc đã trễ nhưng chưa hoàn thành) của nhiều hội thoại. */
    @Query("""
            select t from ConversationSlaTarget t
            where t.sla.conversationId in :conversationIds and t.completedAt is null
              and t.status in (iuh.fit.conversationservice.model.SlaTargetStatus.ACTIVE,
                               iuh.fit.conversationservice.model.SlaTargetStatus.BREACHED)
            """)
    List<ConversationSlaTarget> findOpenByConversationIds(@Param("conversationIds") Collection<String> conversationIds);

    /**
     * Hội thoại đang mở có mục tiêu sắp trễ (đã qua warnAt) hoặc đã trễ mà chưa hoàn thành,
     * sắp theo hạn sớm nhất. Dùng cho view SLA Warning.
     */
    @Query(value = """
            select t.sla.conversationId from ConversationSlaTarget t, Conversation c
            where c.id = t.sla.conversationId and t.tenantId = :tenantId
              and c.status <> iuh.fit.conversationservice.model.ConversationStatus.RESOLVED
              and t.completedAt is null
              and (t.status = iuh.fit.conversationservice.model.SlaTargetStatus.BREACHED
                   or (t.status = iuh.fit.conversationservice.model.SlaTargetStatus.ACTIVE and t.warnAt <= :now))
            group by t.sla.conversationId
            order by min(t.dueAt) asc
            """,
            countQuery = """
            select count(distinct t.sla.conversationId) from ConversationSlaTarget t, Conversation c
            where c.id = t.sla.conversationId and t.tenantId = :tenantId
              and c.status <> iuh.fit.conversationservice.model.ConversationStatus.RESOLVED
              and t.completedAt is null
              and (t.status = iuh.fit.conversationservice.model.SlaTargetStatus.BREACHED
                   or (t.status = iuh.fit.conversationservice.model.SlaTargetStatus.ACTIVE and t.warnAt <= :now))
            """)
    Page<String> findWarningConversationIds(@Param("tenantId") String tenantId,
                                            @Param("now") Instant now,
                                            Pageable pageable);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update ConversationSlaTarget t
               set t.status = iuh.fit.conversationservice.model.SlaTargetStatus.CANCELLED,
                   t.completedAt = :now
             where t.tenantId = :tenantId
               and t.status = iuh.fit.conversationservice.model.SlaTargetStatus.ACTIVE
            """)
    int cancelActiveByTenantId(@Param("tenantId") String tenantId, @Param("now") Instant now);
}
