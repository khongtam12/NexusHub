package iuh.fit.taxonomyservice.service;

import iuh.fit.taxonomyservice.dto.request.CreateAttributeDefinitionRequest;
import iuh.fit.taxonomyservice.dto.request.UpdateAttributeDefinitionRequest;
import iuh.fit.taxonomyservice.dto.response.AttributeDefinitionResponse;
import iuh.fit.taxonomyservice.mapper.TaxonomyMapper;
import iuh.fit.taxonomyservice.model.AttributeDefinition;
import iuh.fit.taxonomyservice.model.EntityType;
import iuh.fit.taxonomyservice.repository.AttributeDefinitionRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class AttributeDefinitionService {
    private final AttributeDefinitionRepository attributeDefinitionRepository;
    private final TaxonomyMapper taxonomyMapper;

    @Value("${taxonomy.attribute-definition.max-per-entity:100}")
    private int maxAttributesPerEntity;

    public AttributeDefinitionService(AttributeDefinitionRepository attributeDefinitionRepository,
            TaxonomyMapper taxonomyMapper) {
        this.attributeDefinitionRepository = attributeDefinitionRepository;
        this.taxonomyMapper = taxonomyMapper;
    }

    @Transactional
    public AttributeDefinitionResponse createAttributeDefinition(String tenantId, CreateAttributeDefinitionRequest request) {
        long activeCount = attributeDefinitionRepository
                .countByTenantIdAndEntityTypeAndArchivedAtIsNull(tenantId, request.getEntityType());
        if (activeCount >= maxAttributesPerEntity) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Đã đạt giới hạn " + maxAttributesPerEntity + " attribute cho " + request.getEntityType());
        }
        AttributeDefinition definition = AttributeDefinition.builder()
                .tenantId(tenantId)
                .entityType(request.getEntityType())
                .key(request.getKey())
                .label(request.getLabel())
                .dataType(request.getDataType())
                .build();
        return taxonomyMapper.toAttributeDefinitionResponse(attributeDefinitionRepository.save(definition));
    }

    @Transactional(readOnly = true)
    public List<AttributeDefinitionResponse> listAttributeDefinitions(String tenantId, EntityType entityType, boolean includeArchived) {
        List<AttributeDefinition> definitions = includeArchived
                ? attributeDefinitionRepository.findByTenantIdAndEntityType(tenantId, entityType)
                : attributeDefinitionRepository.findByTenantIdAndEntityTypeAndArchivedAtIsNull(tenantId, entityType);
        return definitions.stream().map(taxonomyMapper::toAttributeDefinitionResponse).toList();
    }

    @Transactional
    public AttributeDefinitionResponse updateAttributeDefinition(String tenantId, String id, UpdateAttributeDefinitionRequest request) {
        AttributeDefinition definition = attributeDefinitionRepository.findByIdAndTenantId(id, tenantId).orElse(null);
        if (definition == null) {
            return null;
        }
        if (request.getLabel() != null && !request.getLabel().isBlank()) {
            definition.setLabel(request.getLabel());
        }
        return taxonomyMapper.toAttributeDefinitionResponse(attributeDefinitionRepository.save(definition));
    }

    @Transactional
    public boolean deleteAttributeDefinition(String tenantId, String id) {
        AttributeDefinition definition = attributeDefinitionRepository.findByIdAndTenantId(id, tenantId).orElse(null);
        if (definition == null || definition.getArchivedAt() != null) {
            return false;
        }
        definition.setArchivedAt(LocalDateTime.now());
        attributeDefinitionRepository.save(definition);
        return true;
    }
}
