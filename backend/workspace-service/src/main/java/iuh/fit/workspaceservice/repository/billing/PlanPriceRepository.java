package iuh.fit.workspaceservice.repository.billing;

import iuh.fit.workspaceservice.model.billing.PlanPrice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PlanPriceRepository extends JpaRepository<PlanPrice, String> {
    List<PlanPrice> findByPlanVersionIdAndActiveTrueOrderByBillingCycleAsc(String planVersionId);
}
