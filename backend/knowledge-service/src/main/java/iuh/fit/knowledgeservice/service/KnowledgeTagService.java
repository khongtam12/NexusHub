package iuh.fit.knowledgeservice.service;

import feign.FeignException;
import iuh.fit.knowledgeservice.client.TaxonomyServiceClient;
import iuh.fit.knowledgeservice.dto.request.AssignTagRequest;
import iuh.fit.knowledgeservice.dto.response.TagResponse;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

// Epic 1.5 -- gắn tag cho KnowledgeContent qua taxonomy-service. Không tạo
// bảng liên kết ở knowledge-service (knowledge-schema-v0.1.md §2.5): tránh 2
// nguồn sự thật cho cùng 1 liên kết.
@Service
public class KnowledgeTagService {
    private static final String ENTITY_TYPE = "KNOWLEDGE_CONTENT";

    private final TaxonomyServiceClient taxonomyServiceClient;
    private final KnowledgeContentRepository contentRepository;

    public KnowledgeTagService(TaxonomyServiceClient taxonomyServiceClient,
            KnowledgeContentRepository contentRepository) {
        this.taxonomyServiceClient = taxonomyServiceClient;
        this.contentRepository = contentRepository;
    }

    // Ghi thật (tạo tag assignment ở taxonomy-service qua Feign) -- gắn nhầm
    // readOnly=true ở bản đầu (phát hiện lúc audit, 2026-08-20). Không gây
    // lỗi chức năng (không có ghi cục bộ nào bị chặn) nhưng sai ý nghĩa,
    // sửa lại cho đúng.
    @Transactional
    public TagResponse assignTag(String tenantId, String contentId, String tagId, String createdBy) {
        requireContentExists(tenantId, contentId);
        AssignTagRequest request = AssignTagRequest.builder()
                .entityType(ENTITY_TYPE)
                .entityId(contentId)
                .createdBy(createdBy)
                .build();
        return taxonomyServiceClient.assignTag(tagId, tenantId, request);
    }

    @Transactional
    public void unassignTag(String tenantId, String contentId, String tagId) {
        requireContentExists(tenantId, contentId);
        taxonomyServiceClient.unassignTag(tagId, contentId, tenantId, ENTITY_TYPE);
    }

    @Transactional(readOnly = true)
    public List<TagResponse> listTags(String tenantId, String contentId) {
        requireContentExists(tenantId, contentId);
        return taxonomyServiceClient.listTagsForEntity(tenantId, ENTITY_TYPE, contentId);
    }

    /**
     * Ids of the content carrying any of the tags, for the list filter. A filter
     * cannot degrade silently when taxonomy-service is down (it would list content
     * the user did not ask for), so this fails with 503 instead.
     */
    public List<String> listContentIdsForTags(String tenantId, List<String> tagIds) {
        Set<String> ids = new LinkedHashSet<>();
        try {
            for (String tagId : tagIds) {
                List<String> tagged = taxonomyServiceClient.listEntityIdsForTag(tagId, tenantId, ENTITY_TYPE);
                if (tagged != null) {
                    ids.addAll(tagged);
                }
            }
            return List.copyOf(ids);
        } catch (FeignException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Tag filter is temporarily unavailable", e);
        }
    }

    private void requireContentExists(String tenantId, String contentId) {
        if (contentRepository.findByIdAndTenantId(contentId, tenantId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Content not found: " + contentId);
        }
    }
}
