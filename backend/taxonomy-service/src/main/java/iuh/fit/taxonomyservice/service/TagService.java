package iuh.fit.taxonomyservice.service;

import iuh.fit.taxonomyservice.dto.request.AssignTagRequest;
import iuh.fit.taxonomyservice.dto.request.CreateTagRequest;
import iuh.fit.taxonomyservice.dto.response.TagResponse;
import iuh.fit.taxonomyservice.mapper.TaxonomyMapper;
import iuh.fit.taxonomyservice.model.EntityType;
import iuh.fit.taxonomyservice.model.TagAssignment;
import iuh.fit.taxonomyservice.model.TagDefinition;
import iuh.fit.taxonomyservice.repository.TagAssignmentRepository;
import iuh.fit.taxonomyservice.repository.TagDefinitionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class TagService {
    private final TagDefinitionRepository tagDefinitionRepository;
    private final TagAssignmentRepository tagAssignmentRepository;
    private final TaxonomyMapper taxonomyMapper;

    public TagService(TagDefinitionRepository tagDefinitionRepository,
            TagAssignmentRepository tagAssignmentRepository,
            TaxonomyMapper taxonomyMapper) {
        this.tagDefinitionRepository = tagDefinitionRepository;
        this.tagAssignmentRepository = tagAssignmentRepository;
        this.taxonomyMapper = taxonomyMapper;
    }

    @Transactional
    public TagResponse createTag(String tenantId, CreateTagRequest request) {
        TagDefinition tag = TagDefinition.builder()
                .tenantId(tenantId)
                .entityType(request.getEntityType())
                .name(request.getName())
                .color(request.getColor())
                .build();
        return taxonomyMapper.toTagResponse(tagDefinitionRepository.save(tag));
    }

    @Transactional(readOnly = true)
    public List<TagResponse> listTags(String tenantId, EntityType entityType) {
        return tagDefinitionRepository.findByTenantIdAndEntityType(tenantId, entityType).stream()
                .map(taxonomyMapper::toTagResponse)
                .toList();
    }

    @Transactional
    public boolean deleteTag(String tenantId, String tagId) {
        TagDefinition tag = tagDefinitionRepository.findByIdAndTenantId(tagId, tenantId).orElse(null);
        if (tag == null) {
            return false;
        }
        tagAssignmentRepository.deleteByTagId(tagId);
        tagDefinitionRepository.delete(tag);
        return true;
    }

    @Transactional
    public TagResponse assignTag(String tenantId, String tagId, AssignTagRequest request) {
        TagDefinition tag = tagDefinitionRepository.findByIdAndTenantId(tagId, tenantId).orElse(null);
        if (tag == null) {
            return null;
        }
        boolean alreadyAssigned = tagAssignmentRepository
                .findByTagIdAndEntityTypeAndEntityId(tagId, request.getEntityType(), request.getEntityId())
                .isPresent();
        if (!alreadyAssigned) {
            TagAssignment assignment = TagAssignment.builder()
                    .tenantId(tenantId)
                    .tag(tag)
                    .entityType(request.getEntityType())
                    .entityId(request.getEntityId())
                    .createdBy(request.getCreatedBy())
                    .build();
            tagAssignmentRepository.save(assignment);
        }
        return taxonomyMapper.toTagResponse(tag);
    }

    @Transactional
    public boolean unassignTag(String tenantId, String tagId, EntityType entityType, String entityId) {
        TagAssignment assignment = tagAssignmentRepository
                .findByTagIdAndEntityTypeAndEntityId(tagId, entityType, entityId)
                .orElse(null);
        if (assignment == null || !assignment.getTenantId().equals(tenantId)) {
            return false;
        }
        tagAssignmentRepository.delete(assignment);
        return true;
    }

    @Transactional(readOnly = true)
    public List<TagResponse> listTagsForEntity(String tenantId, EntityType entityType, String entityId) {
        List<String> tagIds = tagAssignmentRepository
                .findByTenantIdAndEntityTypeAndEntityId(tenantId, entityType, entityId).stream()
                .map(assignment -> assignment.getTag().getId())
                .toList();
        if (tagIds.isEmpty()) {
            return List.of();
        }
        return tagDefinitionRepository.findAllById(tagIds).stream()
                .map(taxonomyMapper::toTagResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<String> listEntityIdsForTag(String tenantId, String tagId, EntityType entityType) {
        TagDefinition tag = tagDefinitionRepository.findByIdAndTenantId(tagId, tenantId).orElse(null);
        if (tag == null) {
            return List.of();
        }
        return tagAssignmentRepository.findByTagIdAndEntityType(tagId, entityType).stream()
                .map(TagAssignment::getEntityId)
                .toList();
    }

    @Transactional(readOnly = true)
    public Map<String, List<TagResponse>> getTagsForEntities(String tenantId, EntityType entityType, List<String> entityIds) {
        if (entityIds == null || entityIds.isEmpty()) {
            return Map.of();
        }
        List<TagAssignment> assignments = tagAssignmentRepository
                .findByTenantIdAndEntityTypeAndEntityIdIn(tenantId, entityType, entityIds);
        if (assignments.isEmpty()) {
            return Map.of();
        }

        Map<String, TagDefinition> tagsById = tagDefinitionRepository
                .findAllById(assignments.stream().map(assignment -> assignment.getTag().getId()).distinct().toList())
                .stream()
                .collect(Collectors.toMap(TagDefinition::getId, tag -> tag));

        return assignments.stream()
                .collect(Collectors.groupingBy(
                        TagAssignment::getEntityId,
                        Collectors.mapping(
                                assignment -> taxonomyMapper.toTagResponse(tagsById.get(assignment.getTag().getId())),
                                Collectors.toList())));
    }
}
