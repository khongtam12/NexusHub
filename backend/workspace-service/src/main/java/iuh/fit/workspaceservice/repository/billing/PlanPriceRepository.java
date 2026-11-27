package iuh.fit.workspaceservice.repository.billing;

import iuh.fit.workspaceservice.model.billing.PlanPrice;
import org.springframework.data.jpa.repository.JpaRepository;
import iuh.fit.workspaceservice.model.billing.BillingCycle;
import java.util.List;
import java.util.Optional;

public interface PlanPriceRepository extends JpaRepository<PlanPrice, String> {
        List<PlanPrice> findByPlanVersionIdAndActiveTrueOrderByBillingCycleAsc(String planVersionId);

        List<PlanPrice> findByPlanVersionIdOrderByBillingCycleAscCurrencyAsc(String planVersionId);

        Optional<PlanPrice> findByPlanVersionIdAndBillingCycleAndCurrencyIgnoreCaseAndActiveTrue(
                        String planVersionId, BillingCycle billingCycle, String currency);

        Optional<PlanPrice> findByPlanVersionIdAndBillingCycleAndCurrencyIgnoreCase(
                        String planVersionId, BillingCycle billingCycle, String currency);
}
