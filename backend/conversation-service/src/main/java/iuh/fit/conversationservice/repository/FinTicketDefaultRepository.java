package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.FinTicketDefault;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface FinTicketDefaultRepository extends JpaRepository<FinTicketDefault, String> {

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select d from FinTicketDefault d where d.tenantId = :tenantId")
    Optional<FinTicketDefault> findByTenantIdForShare(@Param("tenantId") String tenantId);
}

