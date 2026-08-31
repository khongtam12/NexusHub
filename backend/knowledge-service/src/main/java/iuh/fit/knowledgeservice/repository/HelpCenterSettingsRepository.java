package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.HelpCenterSettings;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface HelpCenterSettingsRepository extends JpaRepository<HelpCenterSettings, String> {
    Optional<HelpCenterSettings> findByTenantId(String tenantId);
}
