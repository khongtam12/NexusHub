package iuh.fit.taxonomyservice.repository;

import iuh.fit.taxonomyservice.model.EntityType;
import iuh.fit.taxonomyservice.model.TagDefinition;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TagDefinitionRepository extends JpaRepository<TagDefinition, String> {
    List<TagDefinition> findByTenantIdAndEntityType(String tenantId, EntityType entityType);

    Optional<TagDefinition> findByIdAndTenantId(String id, String tenantId);
}
