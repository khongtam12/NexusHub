package iuh.fit.taxonomyservice.repository;

import iuh.fit.taxonomyservice.model.AttributeDefinition;
import iuh.fit.taxonomyservice.model.EntityType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AttributeDefinitionRepository extends JpaRepository<AttributeDefinition, String> {
    List<AttributeDefinition> findByTenantIdAndEntityType(String tenantId, EntityType entityType);

    List<AttributeDefinition> findByTenantIdAndEntityTypeAndArchivedAtIsNull(String tenantId, EntityType entityType);

    long countByTenantIdAndEntityTypeAndArchivedAtIsNull(String tenantId, EntityType entityType);

    Optional<AttributeDefinition> findByIdAndTenantId(String id, String tenantId);
}
