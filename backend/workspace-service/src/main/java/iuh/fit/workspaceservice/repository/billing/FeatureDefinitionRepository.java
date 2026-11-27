package iuh.fit.workspaceservice.repository.billing;

import iuh.fit.workspaceservice.model.billing.FeatureDefinition;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface FeatureDefinitionRepository extends JpaRepository<FeatureDefinition, String> {
    Optional<FeatureDefinition> findByFeatureKey(String featureKey);
}
