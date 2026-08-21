package iuh.fit.taxonomyservice.repository;

import iuh.fit.taxonomyservice.model.EntityType;
import iuh.fit.taxonomyservice.model.TagAssignment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TagAssignmentRepository extends JpaRepository<TagAssignment, String> {
    List<TagAssignment> findByTenantIdAndEntityTypeAndEntityId(String tenantId, EntityType entityType, String entityId);

    List<TagAssignment> findByTenantIdAndEntityTypeAndEntityIdIn(String tenantId, EntityType entityType, List<String> entityIds);

    Optional<TagAssignment> findByTagIdAndEntityTypeAndEntityId(String tagId, EntityType entityType, String entityId);

    List<TagAssignment> findByTagId(String tagId);

    List<TagAssignment> findByTagIdAndEntityType(String tagId, EntityType entityType);

    void deleteByTagId(String tagId);
}
