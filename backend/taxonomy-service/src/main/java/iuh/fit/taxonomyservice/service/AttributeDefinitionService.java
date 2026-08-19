package iuh.fit.taxonomyservice.service;

import iuh.fit.taxonomyservice.dto.request.CreateAttributeDefinitionRequest;
import iuh.fit.taxonomyservice.dto.request.UpdateAttributeDefinitionRequest;
import iuh.fit.taxonomyservice.dto.response.AttributeDefinitionResponse;
import iuh.fit.taxonomyservice.event.AttributeDefinitionDeletedEvent;
import iuh.fit.taxonomyservice.mapper.TaxonomyMapper;
import iuh.fit.taxonomyservice.model.AttributeDefinition;
import iuh.fit.taxonomyservice.model.EntityType;
import iuh.fit.taxonomyservice.repository.AttributeDefinitionRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class AttributeDefinitionService {
    private final AttributeDefinitionRepository attributeDefinitionRepository;
    private final TaxonomyMapper taxonomyMapper;
    private final ApplicationEventPublisher eventPublisher;

    public AttributeDefinitionService(AttributeDefinitionRepository attributeDefinitionRepository,
            TaxonomyMapper taxonomyMapper, ApplicationEventPublisher eventPublisher) {
        this.attributeDefinitionRepository = attributeDefinitionRepository;
        this.taxonomyMapper = taxonomyMapper;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public AttributeDefinitionResponse createAttributeDefinition(String tenantId, CreateAttributeDefinitionRequest request) {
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
    public List<AttributeDefinitionResponse> listAttributeDefinitions(String tenantId, EntityType entityType) {
        return attributeDefinitionRepository.findByTenantIdAndEntityType(tenantId, entityType).stream()
                .map(taxonomyMapper::toAttributeDefinitionResponse)
                .toList();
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
        if (definition == null) {
            return false;
        }
        attributeDefinitionRepository.delete(definition);
        eventPublisher.publishEvent(AttributeDefinitionDeletedEvent.builder()
                .tenantId(tenantId)
                .entityType(definition.getEntityType().name())
                .attributeId(definition.getId())
                .attributeKey(definition.getKey())
                .build());
        return true;
    }
}
