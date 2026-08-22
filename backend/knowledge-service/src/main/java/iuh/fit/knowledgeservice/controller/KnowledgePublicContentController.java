package iuh.fit.knowledgeservice.controller;

import iuh.fit.knowledgeservice.dto.response.PublicContentResponse;
import iuh.fit.knowledgeservice.service.KnowledgePublicContentService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

// Epic 5.2 -- công khai, không cần đăng nhập. Nằm dưới /api/v1/knowledge/**
// (route gateway đã có sẵn từ Epic 0.2) thay vì thêm route mới -- khách
// vãng lai không gửi JWT nên AuthorizationFilter cho qua thẳng (userId =
// null -> bypass module-permission check), đúng cơ chế
// /api/v1/public/widget/** của channel-service đang dùng.
@RestController
@RequestMapping("/api/v1/knowledge/public/{tenantId}/contents")
public class KnowledgePublicContentController {
    private final KnowledgePublicContentService publicContentService;

    public KnowledgePublicContentController(KnowledgePublicContentService publicContentService) {
        this.publicContentService = publicContentService;
    }

    @GetMapping
    public ResponseEntity<List<PublicContentResponse>> listPublicContent(@PathVariable String tenantId) {
        return ResponseEntity.ok(publicContentService.listPublicContent(tenantId));
    }

    @GetMapping("/{id}")
    public ResponseEntity<PublicContentResponse> getPublicContent(@PathVariable String tenantId,
            @PathVariable String id) {
        return ResponseEntity.ok(publicContentService.getPublicContent(tenantId, id));
    }
}
