package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.KnowledgeSavedView;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface KnowledgeSavedViewRepository extends JpaRepository<KnowledgeSavedView, String> {
    List<KnowledgeSavedView> findByTenantIdAndOwnerId(String tenantId, String ownerId);

    List<KnowledgeSavedView> findByTenantIdAndSharedTrue(String tenantId);

    Optional<KnowledgeSavedView> findByIdAndTenantId(String id, String tenantId);
}
