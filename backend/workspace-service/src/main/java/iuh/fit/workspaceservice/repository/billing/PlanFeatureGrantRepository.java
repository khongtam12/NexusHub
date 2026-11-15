package iuh.fit.workspaceservice.repository.billing;

import iuh.fit.workspaceservice.model.billing.PlanFeatureGrant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PlanFeatureGrantRepository extends JpaRepository<PlanFeatureGrant, String> {
    List<PlanFeatureGrant> findByPlanVersionId(String planVersionId);
}
