package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.TicketType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TicketTypeRepository extends JpaRepository<TicketType, String> {

    @Query("select t from TicketType t where t.tenantId = :tenantId order by lower(t.name) asc")
    List<TicketType> findAllForTenant(@Param("tenantId") String tenantId);

    Optional<TicketType> findByIdAndTenantId(String id, String tenantId);

    @Query("""
            select count(t) > 0 from TicketType t
            where t.tenantId = :tenantId and lower(t.name) = lower(:name)
              and (:excludeId is null or t.id <> :excludeId)
            """)
    boolean existsDuplicateName(@Param("tenantId") String tenantId,
                                @Param("name") String name,
                                @Param("excludeId") String excludeId);
}
