package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.KnowledgeSource;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface KnowledgeSourceRepository extends JpaRepository<KnowledgeSource, String> {
    List<KnowledgeSource> findByTenantId(String tenantId);

    Optional<KnowledgeSource> findByIdAndTenantId(String id, String tenantId);
}
