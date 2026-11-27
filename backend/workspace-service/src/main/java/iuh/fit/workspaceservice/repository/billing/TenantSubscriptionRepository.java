package iuh.fit.workspaceservice.repository.billing;

import iuh.fit.workspaceservice.model.billing.TenantSubscription;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;

public interface TenantSubscriptionRepository extends JpaRepository<TenantSubscription, String> {
    @EntityGraph(attributePaths = {"tenant", "currentPlanVersion", "currentPlanVersion.plan", "scheduledPlanVersion", "scheduledPlanVersion.plan"})
    Optional<TenantSubscription> findByTenantId(String tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from TenantSubscription s join fetch s.tenant where s.tenant.id = :tenantId")
    Optional<TenantSubscription> findByTenantIdForUpdate(@Param("tenantId") String tenantId);

    long countByCurrentPlanVersion_Plan_Id(String planId);

    @Query("select distinct s.tenant.id from TenantSubscription s where s.currentPlanVersion.plan.id = :planId")
    List<String> findTenantIdsByPlanId(@Param("planId") String planId);
}
