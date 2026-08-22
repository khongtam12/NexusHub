package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.response.PublicContentResponse;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapper;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

// Epic 5.2 (Help Center) -- knowledge-feature-plan-v0.1.md Epic 5. Tách
// riêng khỏi KnowledgeContentService (không phải thêm method vào đó) để
// KHÔNG ai vô tình gọi nhầm 1 method "list" chung rồi lộ draft/internal
// content ra public. Mọi query ở đây PHẢI đi qua
// findBy...TypeAndStatusAndHelpcenterEnabledTrue, không có đường tắt nào
// khác chạm KnowledgeContentRepository.
@Service
public class KnowledgePublicContentService {
    private final KnowledgeContentRepository contentRepository;
    private final KnowledgeMapper mapper;

    public KnowledgePublicContentService(KnowledgeContentRepository contentRepository, KnowledgeMapper mapper) {
        this.contentRepository = contentRepository;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public List<PublicContentResponse> listPublicContent(String tenantId) {
        return contentRepository
                .findByTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(
                        tenantId, ContentType.PUBLIC_ARTICLE, ContentStatus.PUBLISHED)
                .stream()
                .map(mapper::toPublicContentResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public PublicContentResponse getPublicContent(String tenantId, String id) {
        return contentRepository
                .findByIdAndTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(
                        id, tenantId, ContentType.PUBLIC_ARTICLE, ContentStatus.PUBLISHED)
                .map(mapper::toPublicContentResponse)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Content not found: " + id));
    }
}
