package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.request.CreateSavedViewRequest;
import iuh.fit.knowledgeservice.dto.response.SavedViewResponse;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapper;
import iuh.fit.knowledgeservice.model.KnowledgeSavedView;
import iuh.fit.knowledgeservice.repository.KnowledgeSavedViewRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Epic 1.8 -- khớp permission "knowledge:saved_views" đã có sẵn ở
// membership-service. is_shared=false chỉ owner thấy; true = cả tenant thấy
// (knowledge-schema-v0.1.md §2.4).
@Service
public class KnowledgeSavedViewService {
    private final KnowledgeSavedViewRepository savedViewRepository;
    private final KnowledgeMapper mapper;

    public KnowledgeSavedViewService(KnowledgeSavedViewRepository savedViewRepository, KnowledgeMapper mapper) {
        this.savedViewRepository = savedViewRepository;
        this.mapper = mapper;
    }

    @Transactional
    public SavedViewResponse createSavedView(String tenantId, String ownerId, CreateSavedViewRequest request) {
        KnowledgeSavedView savedView = KnowledgeSavedView.builder()
                .tenantId(tenantId)
                .ownerId(ownerId)
                .name(request.getName())
                .filterJson(request.getFilterJson())
                .shared(Boolean.TRUE.equals(request.getShared()))
                .build();
        return mapper.toSavedViewResponse(savedViewRepository.save(savedView));
    }

    // Danh sách hiển thị cho 1 user: view của chính họ + view được share cho
    // cả tenant, gộp lại và loại trùng theo id (1 view có thể vừa là của họ
    // vừa is_shared=true).
    @Transactional(readOnly = true)
    public List<SavedViewResponse> listSavedViews(String tenantId, String ownerId) {
        Map<String, KnowledgeSavedView> byId = new LinkedHashMap<>();
        for (KnowledgeSavedView v : savedViewRepository.findByTenantIdAndOwnerId(tenantId, ownerId)) {
            byId.put(v.getId(), v);
        }
        for (KnowledgeSavedView v : savedViewRepository.findByTenantIdAndSharedTrue(tenantId)) {
            byId.put(v.getId(), v);
        }
        return byId.values().stream().map(mapper::toSavedViewResponse).toList();
    }

    @Transactional
    public void deleteSavedView(String tenantId, String ownerId, String id) {
        KnowledgeSavedView savedView = savedViewRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Saved view not found: " + id));
        if (!savedView.getOwnerId().equals(ownerId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the owner can delete this saved view");
        }
        savedViewRepository.delete(savedView);
    }
}
