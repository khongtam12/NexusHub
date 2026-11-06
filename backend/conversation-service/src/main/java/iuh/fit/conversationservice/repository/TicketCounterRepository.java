package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.TicketCounter;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TicketCounterRepository extends JpaRepository<TicketCounter, String> {

    /**
     * Cấp mã ticket kế tiếp của workspace, nguyên tử kể cả khi nhiều request cùng lúc
     * (Postgres INSERT ... ON CONFLICT ... RETURNING).
     */
    @Query(value = """
            insert into ticket_counters (tenant_id, last_number) values (:tenantId, 1)
            on conflict (tenant_id) do update set last_number = ticket_counters.last_number + 1
            returning last_number
            """, nativeQuery = true)
    long nextNumber(@Param("tenantId") String tenantId);
}
