package iuh.fit.workspaceservice.repository.billing;

import iuh.fit.workspaceservice.model.billing.SubscriptionChange;
import iuh.fit.workspaceservice.model.billing.SubscriptionChangeStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;

import java.util.Optional;

public interface SubscriptionChangeRepository extends JpaRepository<SubscriptionChange, String> {
    @Query("""
            select change.id
              from SubscriptionChange change
             where change.status = :status
               and change.effectiveAt <= :now
               and change.tenantSubscription.status <> iuh.fit.workspaceservice.model.billing.SubscriptionStatus.SUSPENDED
             order by change.effectiveAt asc, change.id asc
            """)
    List<String> findDueIds(@Param("status") SubscriptionChangeStatus status,
            @Param("now") LocalDateTime now, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = {
            "tenantSubscription",
            "tenantSubscription.tenant",
            "tenantSubscription.currentPlanVersion",
            "targetPlanVersion",
            "targetPlanVersion.plan"
    })
    @Query("select change from SubscriptionChange change where change.id = :id")
    Optional<SubscriptionChange> findByIdForUpdate(@Param("id") String id);

    @EntityGraph(attributePaths = {"tenantSubscription", "targetPlanVersion", "targetPlanVersion.plan"})
    Optional<SubscriptionChange> findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
            String tenantId, SubscriptionChangeStatus status);

    @EntityGraph(attributePaths = {"tenantSubscription", "targetPlanVersion", "targetPlanVersion.plan"})
    Optional<SubscriptionChange> findByIdAndTenantSubscriptionTenantId(String id, String tenantId);
}
