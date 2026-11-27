package iuh.fit.workspaceservice.repository.billing;

import iuh.fit.workspaceservice.model.billing.QuotaDefinition;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface QuotaDefinitionRepository extends JpaRepository<QuotaDefinition, String> {
    Optional<QuotaDefinition> findByQuotaKey(String quotaKey);
}
