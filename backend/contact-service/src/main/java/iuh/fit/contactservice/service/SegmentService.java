package iuh.fit.contactservice.service;

import feign.FeignException;
import tools.jackson.databind.ObjectMapper;
import iuh.fit.contactservice.client.TaxonomyServiceClient;
import iuh.fit.contactservice.dto.request.BatchTagAssignmentRequest;
import iuh.fit.contactservice.dto.request.CreateSegmentRequest;
import iuh.fit.contactservice.dto.request.UpdateSegmentRequest;
import iuh.fit.contactservice.dto.response.AttributeDefinitionResponse;
import iuh.fit.contactservice.dto.response.CompanyResponse;
import iuh.fit.contactservice.dto.response.ContactResponse;
import iuh.fit.contactservice.dto.response.SegmentResponse;
import iuh.fit.contactservice.dto.response.TagResponse;
import iuh.fit.contactservice.mapper.CompanyMapper;
import iuh.fit.contactservice.mapper.ContactMapper;
import iuh.fit.contactservice.model.Company;
import iuh.fit.contactservice.model.Contact;
import iuh.fit.contactservice.model.Segment;
import iuh.fit.contactservice.model.SegmentEntityType;
import iuh.fit.contactservice.model.SegmentRule;
import iuh.fit.contactservice.repository.ContactRepository;
import iuh.fit.contactservice.repository.SegmentRepository;
import iuh.fit.contactservice.service.SegmentQueryBuilder.SqlFragment;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
public class SegmentService {
    private final SegmentRepository segmentRepository;
    private final TaxonomyServiceClient taxonomyServiceClient;
    private final ObjectMapper objectMapper;
    private final ContactMapper contactMapper;
    private final CompanyMapper companyMapper;
    private final ContactRepository contactRepository;

    @PersistenceContext
    private EntityManager entityManager;

    public SegmentService(SegmentRepository segmentRepository, TaxonomyServiceClient taxonomyServiceClient,
            ObjectMapper objectMapper, ContactMapper contactMapper, CompanyMapper companyMapper,
            ContactRepository contactRepository) {
        this.segmentRepository = segmentRepository;
        this.taxonomyServiceClient = taxonomyServiceClient;
        this.objectMapper = objectMapper;
        this.contactMapper = contactMapper;
        this.companyMapper = companyMapper;
        this.contactRepository = contactRepository;
    }

    @Transactional
    public SegmentResponse createSegment(String tenantId, CreateSegmentRequest request) {
        Segment segment = Segment.builder()
                .tenantId(tenantId)
                .name(request.getName())
                .entityType(request.getEntityType())
                .rule(request.getRule())
                .build();
        validateActiveAttributeReferences(tenantId, segment.getEntityType(), segment.getRule());
        evaluateRule(tenantId, segment.getEntityType(), segment.getRule(), org.springframework.data.domain.PageRequest.of(0, 1));
        return toResponse(segmentRepository.save(segment));
    }

    private void validateActiveAttributeReferences(String tenantId, SegmentEntityType entityType, SegmentRule rule) {
        Set<String> keys = new HashSet<>();
        collectAttributeKeys(rule, keys);
        if (keys.isEmpty()) {
            return;
        }
        Set<String> activeKeys = taxonomyServiceClient.listAttributeDefinitions(tenantId, entityType.name(), false).stream()
                .map(AttributeDefinitionResponse::getKey)
                .collect(Collectors.toSet());
        for (String key : keys) {
            if (!activeKeys.contains(key)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Attribute key '" + key + "' đã ngừng dùng (archived), không thể dùng trong segment mới/cập nhật");
            }
        }
    }

    @Transactional(readOnly = true)
    public List<SegmentResponse> listSegments(String tenantId, SegmentEntityType entityType) {
        return segmentRepository.findByTenantIdAndEntityType(tenantId, entityType).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public SegmentResponse getSegmentById(String tenantId, String id) {
        Segment segment = segmentRepository.findByTenantIdAndId(tenantId, id);
        return segment == null ? null : toResponse(segment);
    }

    @Transactional(readOnly = true)
    public List<SegmentResponse> findSegmentsReferencingAttribute(String tenantId, SegmentEntityType entityType, String attributeKey) {
        return segmentRepository.findByTenantIdAndEntityType(tenantId, entityType).stream()
                .filter(segment -> referencesAttributeKey(segment.getRule(), attributeKey))
                .map(this::toResponse)
                .toList();
    }

    private boolean referencesAttributeKey(SegmentRule rule, String attributeKey) {
        if (rule == null) {
            return false;
        }
        if (rule.getConditions() != null) {
            return rule.getConditions().stream().anyMatch(child -> referencesAttributeKey(child, attributeKey));
        }
        return "ATTRIBUTE".equals(rule.getType()) && attributeKey.equals(rule.getKey());
    }

    @Transactional
    public SegmentResponse updateSegment(String tenantId, String id, UpdateSegmentRequest request) {
        Segment segment = segmentRepository.findByTenantIdAndId(tenantId, id);
        if (segment == null) {
            return null;
        }
        if (request.getName() != null) {
            segment.setName(request.getName());
        }
        if (request.getRule() != null) {
            validateActiveAttributeReferences(tenantId, segment.getEntityType(), request.getRule());
            evaluateRule(tenantId, segment.getEntityType(), request.getRule(), org.springframework.data.domain.PageRequest.of(0, 1));
            segment.setRule(request.getRule());
        }
        return toResponse(segmentRepository.save(segment));
    }

    @Transactional
    public boolean deleteSegment(String tenantId, String id) {
        Segment segment = segmentRepository.findByTenantIdAndId(tenantId, id);
        if (segment == null) {
            return false;
        }
        segmentRepository.delete(segment);
        return true;
    }

    @Transactional(readOnly = true)
    public Page<Object> evaluateSegment(String tenantId, String id, Pageable pageable) {
        Segment segment = segmentRepository.findByTenantIdAndId(tenantId, id);
        if (segment == null) {
            return null;
        }
        return toResponses(tenantId, segment.getEntityType(),
                evaluateRule(tenantId, segment.getEntityType(), segment.getRule(), pageable));
    }

    @Transactional(readOnly = true)
    public Long countSegment(String tenantId, String id) {
        Segment segment = segmentRepository.findByTenantIdAndId(tenantId, id);
        if (segment == null) {
            return null;
        }
        return countRule(tenantId, segment.getEntityType(), segment.getRule());
    }

    @Transactional(readOnly = true)
    public Page<Object> previewRule(String tenantId, SegmentEntityType entityType, SegmentRule rule, Pageable pageable) {
        return toResponses(tenantId, entityType, evaluateRule(tenantId, entityType, rule, pageable));
    }

    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public List<String> resolveContactIds(String tenantId, String segmentId) {
        Segment segment = segmentRepository.findByTenantIdAndId(tenantId, segmentId);
        if (segment == null) {
            return List.of();
        }
        Map<String, List<String>> tagMatchedIds = resolveTagConditions(tenantId, segment.getEntityType(), segment.getRule());
        Map<String, String> attributeDataTypes = resolveAttributeDataTypes(tenantId, segment.getEntityType(), segment.getRule());
        SqlFragment where = SegmentQueryBuilder.build(segment.getRule(), fieldsFor(segment.getEntityType()), tagMatchedIds, objectMapper, attributeDataTypes);
        String sql = "SELECT id FROM " + tableFor(segment.getEntityType()) + " WHERE tenant_id = ? AND (" + where.sql() + ")";
        Query query = entityManager.createNativeQuery(sql);
        bindParams(query, tenantId, where.params(), null, null);
        return query.getResultList();
    }

    /**
     * Maps segment rows like the regular contact/company lists do, tags (and a
     * company's people count) included, so a segment view shows the same columns.
     */
    private Page<Object> toResponses(String tenantId, SegmentEntityType entityType, Page<Object> raw) {
        if (entityType == SegmentEntityType.CONTACT) {
            List<String> ids = raw.getContent().stream().map(e -> ((Contact) e).getId()).toList();
            Map<String, List<TagResponse>> tags = loadTagsFor(tenantId, "CONTACT", ids);
            return raw.<Object>map(entity -> {
                ContactResponse response = contactMapper.toContactResponse((Contact) entity);
                response.setTags(tags.getOrDefault(response.getId(), List.of()));
                return response;
            });
        }
        List<String> ids = raw.getContent().stream().map(e -> ((Company) e).getId()).toList();
        Map<String, List<TagResponse>> tags = loadTagsFor(tenantId, "COMPANY", ids);
        Map<String, Long> counts = ids.isEmpty() ? Map.of()
                : contactRepository.countByCompanyIdIn(ids).stream().collect(Collectors.toMap(
                        ContactRepository.CompanyContactCount::getCompanyId,
                        ContactRepository.CompanyContactCount::getCount));
        return raw.<Object>map(entity -> {
            CompanyResponse response = companyMapper.toCompanyResponse((Company) entity);
            response.setTags(tags.getOrDefault(response.getId(), List.of()));
            response.setContactCount(counts.getOrDefault(response.getId(), 0L));
            return response;
        });
    }

    /** Tags are display only here: when taxonomy-service is down the rows still load, without tags. */
    private Map<String, List<TagResponse>> loadTagsFor(String tenantId, String entityType, List<String> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        try {
            Map<String, List<TagResponse>> tags = taxonomyServiceClient.getTagsForEntities(
                    BatchTagAssignmentRequest.builder().tenantId(tenantId).entityType(entityType).entityIds(ids).build());
            return tags == null ? Map.of() : tags;
        } catch (FeignException e) {
            log.warn("Could not load tags for {} segment rows of tenant {}: {}", ids.size(), tenantId, e.getMessage());
            return Map.of();
        }
    }

    private Page<Object> evaluateRule(String tenantId, SegmentEntityType entityType, SegmentRule rule, Pageable pageable) {
        Map<String, SegmentFieldRegistry.FieldMeta> fields = fieldsFor(entityType);
        String table = tableFor(entityType);
        Class<?> entityClass = entityClassFor(entityType);

        Map<String, List<String>> tagMatchedIds = resolveTagConditions(tenantId, entityType, rule);
        Map<String, String> attributeDataTypes = resolveAttributeDataTypes(tenantId, entityType, rule);
        SqlFragment where = SegmentQueryBuilder.build(rule, fields, tagMatchedIds, objectMapper, attributeDataTypes);

        String dataSql = "SELECT * FROM " + table + " WHERE tenant_id = ? AND (" + where.sql() + ") "
                + "ORDER BY created_at DESC LIMIT ? OFFSET ?";
        Query dataQuery = entityManager.createNativeQuery(dataSql, entityClass);
        bindParams(dataQuery, tenantId, where.params(), pageable.getPageSize(), pageable.getOffset());
        @SuppressWarnings("unchecked")
        List<Object> results = dataQuery.getResultList();

        long total = countInternal(tenantId, table, where);
        return new PageImpl<>(results, pageable, total);
    }

    private Long countRule(String tenantId, SegmentEntityType entityType, SegmentRule rule) {
        Map<String, SegmentFieldRegistry.FieldMeta> fields = fieldsFor(entityType);
        String table = tableFor(entityType);
        Map<String, List<String>> tagMatchedIds = resolveTagConditions(tenantId, entityType, rule);
        Map<String, String> attributeDataTypes = resolveAttributeDataTypes(tenantId, entityType, rule);
        SqlFragment where = SegmentQueryBuilder.build(rule, fields, tagMatchedIds, objectMapper, attributeDataTypes);
        return countInternal(tenantId, table, where);
    }

    private long countInternal(String tenantId, String table, SqlFragment where) {
        String countSql = "SELECT COUNT(*) FROM " + table + " WHERE tenant_id = ? AND (" + where.sql() + ")";
        Query countQuery = entityManager.createNativeQuery(countSql);
        bindParams(countQuery, tenantId, where.params(), null, null);
        return ((Number) countQuery.getSingleResult()).longValue();
    }

    private void bindParams(Query query, String tenantId, List<Object> whereParams, Integer limit, Long offset) {
        int idx = 1;
        query.setParameter(idx++, tenantId);
        for (Object p : whereParams) {
            query.setParameter(idx++, p);
        }
        if (limit != null) {
            query.setParameter(idx++, limit);
        }
        if (offset != null) {
            query.setParameter(idx++, offset);
        }
    }

    private Map<String, List<String>> resolveTagConditions(String tenantId, SegmentEntityType entityType, SegmentRule rule) {
        Set<String> tagIds = new HashSet<>();
        collectTagIds(rule, tagIds);
        Map<String, List<String>> result = new HashMap<>();
        for (String tagId : tagIds) {
            result.put(tagId, taxonomyServiceClient.listEntityIdsForTag(tagId, tenantId, entityType.name()));
        }
        return result;
    }

    private void collectTagIds(SegmentRule rule, Set<String> out) {
        if (rule == null) {
            return;
        }
        if (rule.getConditions() != null) {
            for (SegmentRule child : rule.getConditions()) {
                collectTagIds(child, out);
            }
        } else if ("TAG".equals(rule.getType())) {
            out.add(rule.getTagId());
        }
    }

    private Map<String, String> resolveAttributeDataTypes(String tenantId, SegmentEntityType entityType, SegmentRule rule) {
        Set<String> keys = new HashSet<>();
        collectAttributeKeys(rule, keys);
        if (keys.isEmpty()) {
            return Map.of();
        }
        return taxonomyServiceClient.listAttributeDefinitions(tenantId, entityType.name(), true).stream()
                .filter(def -> keys.contains(def.getKey()))
                .collect(Collectors.toMap(AttributeDefinitionResponse::getKey, AttributeDefinitionResponse::getDataType));
    }

    private void collectAttributeKeys(SegmentRule rule, Set<String> out) {
        if (rule == null) {
            return;
        }
        if (rule.getConditions() != null) {
            for (SegmentRule child : rule.getConditions()) {
                collectAttributeKeys(child, out);
            }
        } else if ("ATTRIBUTE".equals(rule.getType())) {
            out.add(rule.getKey());
        }
    }

    private Map<String, SegmentFieldRegistry.FieldMeta> fieldsFor(SegmentEntityType entityType) {
        return entityType == SegmentEntityType.CONTACT
                ? SegmentFieldRegistry.CONTACT_FIELDS
                : SegmentFieldRegistry.COMPANY_FIELDS;
    }

    private String tableFor(SegmentEntityType entityType) {
        return entityType == SegmentEntityType.CONTACT ? "contacts" : "companies";
    }

    private Class<?> entityClassFor(SegmentEntityType entityType) {
        return entityType == SegmentEntityType.CONTACT ? Contact.class : Company.class;
    }

    private SegmentResponse toResponse(Segment segment) {
        return SegmentResponse.builder()
                .id(segment.getId())
                .tenantId(segment.getTenantId())
                .name(segment.getName())
                .entityType(segment.getEntityType().name())
                .rule(segment.getRule())
                .createdAt(segment.getCreatedAt())
                .updatedAt(segment.getUpdatedAt())
                .build();
    }
}
