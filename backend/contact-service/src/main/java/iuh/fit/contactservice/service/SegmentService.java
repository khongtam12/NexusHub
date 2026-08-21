package iuh.fit.contactservice.service;

import tools.jackson.databind.ObjectMapper;
import iuh.fit.contactservice.client.TaxonomyServiceClient;
import iuh.fit.contactservice.dto.request.CreateSegmentRequest;
import iuh.fit.contactservice.dto.request.UpdateSegmentRequest;
import iuh.fit.contactservice.dto.response.SegmentResponse;
import iuh.fit.contactservice.mapper.CompanyMapper;
import iuh.fit.contactservice.mapper.ContactMapper;
import iuh.fit.contactservice.model.Company;
import iuh.fit.contactservice.model.Contact;
import iuh.fit.contactservice.model.Segment;
import iuh.fit.contactservice.model.SegmentEntityType;
import iuh.fit.contactservice.model.SegmentRule;
import iuh.fit.contactservice.repository.SegmentRepository;
import iuh.fit.contactservice.service.SegmentQueryBuilder.SqlFragment;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class SegmentService {
    private final SegmentRepository segmentRepository;
    private final TaxonomyServiceClient taxonomyServiceClient;
    private final ObjectMapper objectMapper;
    private final ContactMapper contactMapper;
    private final CompanyMapper companyMapper;

    @PersistenceContext
    private EntityManager entityManager;

    public SegmentService(SegmentRepository segmentRepository, TaxonomyServiceClient taxonomyServiceClient,
            ObjectMapper objectMapper, ContactMapper contactMapper, CompanyMapper companyMapper) {
        this.segmentRepository = segmentRepository;
        this.taxonomyServiceClient = taxonomyServiceClient;
        this.objectMapper = objectMapper;
        this.contactMapper = contactMapper;
        this.companyMapper = companyMapper;
    }

    @Transactional
    public SegmentResponse createSegment(String tenantId, CreateSegmentRequest request) {
        Segment segment = Segment.builder()
                .tenantId(tenantId)
                .name(request.getName())
                .entityType(request.getEntityType())
                .rule(request.getRule())
                .build();
        // Chay thu (size=1) de fail-fast ngay luc luu neu rule sai cau truc.
        evaluateRule(tenantId, segment.getEntityType(), segment.getRule(), org.springframework.data.domain.PageRequest.of(0, 1));
        return toResponse(segmentRepository.save(segment));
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
        Page<Object> raw = evaluateRule(tenantId, segment.getEntityType(), segment.getRule(), pageable);
        return raw.map(entity -> mapEntity(segment.getEntityType(), entity));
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
        Page<Object> raw = evaluateRule(tenantId, entityType, rule, pageable);
        return raw.map(entity -> mapEntity(entityType, entity));
    }

    /** Dung cho bulk action (F6) - chi lay id, re hon SELECT * vi khong can hydrate entity day du. */
    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public List<String> resolveContactIds(String tenantId, String segmentId) {
        Segment segment = segmentRepository.findByTenantIdAndId(tenantId, segmentId);
        if (segment == null) {
            return List.of();
        }
        Map<String, List<String>> tagMatchedIds = resolveTagConditions(tenantId, segment.getEntityType(), segment.getRule());
        SqlFragment where = SegmentQueryBuilder.build(segment.getRule(), fieldsFor(segment.getEntityType()), tagMatchedIds, objectMapper);
        String sql = "SELECT id FROM " + tableFor(segment.getEntityType()) + " WHERE tenant_id = ? AND (" + where.sql() + ")";
        Query query = entityManager.createNativeQuery(sql);
        bindParams(query, tenantId, where.params(), null, null);
        return query.getResultList();
    }

    private Object mapEntity(SegmentEntityType entityType, Object entity) {
        return entityType == SegmentEntityType.CONTACT
                ? contactMapper.toContactResponse((Contact) entity)
                : companyMapper.toCompanyResponse((Company) entity);
    }

    private Page<Object> evaluateRule(String tenantId, SegmentEntityType entityType, SegmentRule rule, Pageable pageable) {
        Map<String, SegmentFieldRegistry.FieldMeta> fields = fieldsFor(entityType);
        String table = tableFor(entityType);
        Class<?> entityClass = entityClassFor(entityType);

        Map<String, List<String>> tagMatchedIds = resolveTagConditions(tenantId, entityType, rule);
        SqlFragment where = SegmentQueryBuilder.build(rule, fields, tagMatchedIds, objectMapper);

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
        SqlFragment where = SegmentQueryBuilder.build(rule, fields, tagMatchedIds, objectMapper);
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

    /** Duyet cay tim toan bo la TAG, goi taxonomy-service resolve 1 lan/tagId (khong lap lai). */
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
