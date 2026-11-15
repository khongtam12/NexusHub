package iuh.fit.workspaceservice.repository.billing;

import iuh.fit.workspaceservice.model.billing.TenantSubscription;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TenantSubscriptionRepository extends JpaRepository<TenantSubscription, String> {
    @EntityGraph(attributePaths = {"tenant", "currentPlanVersion", "currentPlanVersion.plan", "scheduledPlanVersion", "scheduledPlanVersion.plan"})
    Optional<TenantSubscription> findByTenantId(String tenantId);
}
