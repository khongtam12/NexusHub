package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.Ticket;
import iuh.fit.conversationservice.model.TicketPriority;
import iuh.fit.conversationservice.model.TicketStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TicketRepository extends JpaRepository<Ticket, String> {

    @Query("select t from Ticket t where t.conversation.id = ?1")
    Optional<Ticket> findByConversationId(String conversationId);

    Optional<Ticket> findByIdAndTenantId(String id, String tenantId);

    @Query("select count(t) > 0 from Ticket t where t.type.id = ?1")
    boolean existsByTypeId(String typeId);

    @Query("select t from Ticket t where t.conversation.id in ?1")
    List<Ticket> findByConversationIdIn(Collection<String> conversationIds);

    @Query(value = """
            select c.id from Ticket t join t.conversation c left join c.inbox i
            where t.tenantId = :tenantId
              and t.status in :statuses
              and (:typeId is null or t.type.id = :typeId)
              and (:priority is null or t.priority = :priority)
              and (:restricted = false or i is null
                   or (:memberId is not null
                       and (c.assignedAgentId = :memberId
                            or i.id in (select tm.inbox.id from TeamInboxMember tm where tm.memberId = :memberId))))
            order by case t.priority
                       when iuh.fit.conversationservice.model.TicketPriority.URGENT then 0
                       when iuh.fit.conversationservice.model.TicketPriority.HIGH then 1
                       when iuh.fit.conversationservice.model.TicketPriority.NORMAL then 2
                       else 3 end,
                     t.updatedAt desc, t.number desc
            """,
            countQuery = """
            select count(t) from Ticket t join t.conversation c left join c.inbox i
            where t.tenantId = :tenantId
              and t.status in :statuses
              and (:typeId is null or t.type.id = :typeId)
              and (:priority is null or t.priority = :priority)
              and (:restricted = false or i is null
                   or (:memberId is not null
                       and (c.assignedAgentId = :memberId
                            or i.id in (select tm.inbox.id from TeamInboxMember tm where tm.memberId = :memberId))))
            """)
    Page<String> findConversationIds(@Param("tenantId") String tenantId,
                                     @Param("statuses") Collection<TicketStatus> statuses,
                                     @Param("typeId") String typeId,
                                     @Param("priority") TicketPriority priority,
                                     @Param("restricted") boolean restricted,
                                     @Param("memberId") String memberId,
                                     Pageable pageable);

    long countByTenantIdAndStatusIn(String tenantId, Collection<TicketStatus> statuses);

    @Query("""
            select count(t) from Ticket t join t.conversation c left join c.inbox i
            where t.tenantId = :tenantId
              and t.status in :statuses
              and (:restricted = false or i is null
                   or (:memberId is not null
                       and (c.assignedAgentId = :memberId
                            or i.id in (select tm.inbox.id from TeamInboxMember tm where tm.memberId = :memberId))))
            """)
    long countVisible(@Param("tenantId") String tenantId,
                      @Param("statuses") Collection<TicketStatus> statuses,
                      @Param("restricted") boolean restricted,
                      @Param("memberId") String memberId);
}
