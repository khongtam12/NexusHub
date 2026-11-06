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

    Optional<Ticket> findByConversationId(String conversationId);

    Optional<Ticket> findByIdAndTenantId(String id, String tenantId);

    boolean existsByTypeId(String typeId);

    List<Ticket> findByConversationIdIn(Collection<String> conversationIds);

    /**
     * Một trang id hội thoại cho view Tickets. {@code statuses} rỗng thì không lọc trạng thái.
     * Ticket gấp lên trước (Khẩn cấp → Thấp), cùng mức thì ticket mới cập nhật lên trước.
     */
    @Query(value = """
            select t.conversationId from Ticket t
            where t.tenantId = :tenantId
              and t.status in :statuses
              and (:typeId is null or t.typeId = :typeId)
              and (:priority is null or t.priority = :priority)
            order by case t.priority
                       when iuh.fit.conversationservice.model.TicketPriority.URGENT then 0
                       when iuh.fit.conversationservice.model.TicketPriority.HIGH then 1
                       when iuh.fit.conversationservice.model.TicketPriority.NORMAL then 2
                       else 3 end,
                     t.updatedAt desc, t.number desc
            """,
            countQuery = """
            select count(t) from Ticket t
            where t.tenantId = :tenantId
              and t.status in :statuses
              and (:typeId is null or t.typeId = :typeId)
              and (:priority is null or t.priority = :priority)
            """)
    Page<String> findConversationIds(@Param("tenantId") String tenantId,
                                     @Param("statuses") Collection<TicketStatus> statuses,
                                     @Param("typeId") String typeId,
                                     @Param("priority") TicketPriority priority,
                                     Pageable pageable);

    long countByTenantIdAndStatusIn(String tenantId, Collection<TicketStatus> statuses);
}
