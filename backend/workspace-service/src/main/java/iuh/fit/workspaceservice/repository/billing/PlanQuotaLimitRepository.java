package iuh.fit.workspaceservice.repository.billing;

import iuh.fit.workspaceservice.model.billing.PlanQuotaLimit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PlanQuotaLimitRepository extends JpaRepository<PlanQuotaLimit, String> {
    List<PlanQuotaLimit> findByPlanVersionId(String planVersionId);
}
