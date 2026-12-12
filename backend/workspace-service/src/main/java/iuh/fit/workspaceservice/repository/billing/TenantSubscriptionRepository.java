package iuh.fit.workspaceservice.repository.billing;

import iuh.fit.workspaceservice.model.billing.TenantSubscription;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface TenantSubscriptionRepository extends JpaRepository<TenantSubscription, String> {
    @EntityGraph(attributePaths = { "tenant", "currentPlanVersion", "currentPlanVersion.plan", "scheduledPlanVersion",
            "scheduledPlanVersion.plan" })
    Optional<TenantSubscription> findByTenantId(String tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from TenantSubscription s join fetch s.tenant where s.tenant.id = :tenantId")
    Optional<TenantSubscription> findByTenantIdForUpdate(@Param("tenantId") String tenantId);

    @Query("""
            select s.tenant.id
              from TenantSubscription s
             where (s.status = iuh.fit.workspaceservice.model.billing.SubscriptionStatus.TRIAL
                    and s.trialEndsAt is not null
                    and s.trialEndsAt <= :now)
                or ((s.status = iuh.fit.workspaceservice.model.billing.SubscriptionStatus.ACTIVE
                     or s.status = iuh.fit.workspaceservice.model.billing.SubscriptionStatus.CANCELED)
                    and s.currentPeriodEnd is not null
                    and s.currentPeriodEnd <= :now)
                or (s.status = iuh.fit.workspaceservice.model.billing.SubscriptionStatus.PAST_DUE
                    and (s.currentPeriodEnd is null or s.currentPeriodEnd <= :pastDueCutoff))
             order by s.currentPeriodEnd asc, s.id asc
            """)
    List<String> findOverdueTenantIds(
            @Param("now") LocalDateTime now,
            @Param("pastDueCutoff") LocalDateTime pastDueCutoff,
            Pageable pageable);

    long countByCurrentPlanVersion_Plan_Id(String planId);

    @Query("select distinct s.tenant.id from TenantSubscription s where s.currentPlanVersion.plan.id = :planId")
    List<String> findTenantIdsByPlanId(@Param("planId") String planId);
}
