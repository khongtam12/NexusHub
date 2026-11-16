package iuh.fit.workspaceservice.repository.billing;

import iuh.fit.workspaceservice.model.billing.PlanPrice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PlanPriceRepository extends JpaRepository<PlanPrice, String> {
    List<PlanPrice> findByPlanVersionIdAndActiveTrueOrderByBillingCycleAsc(String planVersionId);
    Optional<PlanPrice> findByPlanVersionIdAndBillingCycleAndCurrencyIgnoreCaseAndActiveTrue(
            String planVersionId, iuh.fit.workspaceservice.model.billing.BillingCycle billingCycle, String currency);
}
