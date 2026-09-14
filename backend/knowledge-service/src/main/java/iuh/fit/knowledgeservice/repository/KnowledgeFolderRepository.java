package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.KnowledgeFolder;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface KnowledgeFolderRepository extends JpaRepository<KnowledgeFolder, String> {
    List<KnowledgeFolder> findByTenantIdAndParentId(String tenantId, String parentId);

    Optional<KnowledgeFolder> findByIdAndTenantId(String id, String tenantId);

    List<KnowledgeFolder> findByTenantId(String tenantId);

    List<KnowledgeFolder> findByTenantIdAndIdIn(String tenantId, Collection<String> ids);
}
