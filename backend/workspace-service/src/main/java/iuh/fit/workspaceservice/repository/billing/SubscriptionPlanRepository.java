package iuh.fit.workspaceservice.repository.billing;

import iuh.fit.workspaceservice.model.billing.SubscriptionPlan;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SubscriptionPlanRepository extends JpaRepository<SubscriptionPlan, String> {
    Optional<SubscriptionPlan> findByCodeIgnoreCase(String code);
    List<SubscriptionPlan> findByActiveTrueOrderByTierRankAsc();
    List<SubscriptionPlan> findAllByOrderByTierRankAsc();
}
