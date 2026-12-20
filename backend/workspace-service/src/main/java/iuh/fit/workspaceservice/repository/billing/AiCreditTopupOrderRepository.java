package iuh.fit.workspaceservice.repository.billing;

import iuh.fit.workspaceservice.model.billing.AiCreditTopupOrder;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AiCreditTopupOrderRepository extends JpaRepository<AiCreditTopupOrder, String> {

    Optional<AiCreditTopupOrder> findByTenantIdAndIdempotencyKey(String tenantId, String idempotencyKey);

    Optional<AiCreditTopupOrder> findByIdAndTenantId(String id, String tenantId);

    List<AiCreditTopupOrder> findTop20ByTenantIdOrderByCreatedAtDesc(String tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM AiCreditTopupOrder o WHERE o.orderNumber = :orderNumber")
    Optional<AiCreditTopupOrder> findByOrderNumberForUpdate(@Param("orderNumber") String orderNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM AiCreditTopupOrder o WHERE o.id = :id AND o.tenantId = :tenantId")
    Optional<AiCreditTopupOrder> findByIdAndTenantIdForUpdate(
            @Param("id") String id,
            @Param("tenantId") String tenantId);
}
