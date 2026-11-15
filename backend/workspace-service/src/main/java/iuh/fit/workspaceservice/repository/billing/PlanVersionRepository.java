package iuh.fit.workspaceservice.repository.billing;

import iuh.fit.workspaceservice.model.billing.PlanVersion;
import iuh.fit.workspaceservice.model.billing.PlanVersionStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PlanVersionRepository extends JpaRepository<PlanVersion, String> {
    Optional<PlanVersion> findFirstByPlanCodeIgnoreCaseAndStatusOrderByVersionNumberDesc(
            String planCode, PlanVersionStatus status);
    List<PlanVersion> findByStatusOrderByPlanTierRankAscVersionNumberDesc(PlanVersionStatus status);
}
