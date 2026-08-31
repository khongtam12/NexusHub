package iuh.fit.knowledgeservice.controller;

import iuh.fit.knowledgeservice.dto.response.HelpCenterCategoryResponse;
import iuh.fit.knowledgeservice.dto.response.PublicContentResponse;
import iuh.fit.knowledgeservice.dto.response.PublicHelpCenterSettingsResponse;
import iuh.fit.knowledgeservice.service.KnowledgePublicContentService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

// Epic 5.2 -- công khai, không cần đăng nhập. Nằm dưới /api/v1/knowledge/**
// (route gateway đã có sẵn từ Epic 0.2) thay vì thêm route mới -- khách
// vãng lai không gửi JWT nên AuthorizationFilter cho qua thẳng (userId =
// null -> bypass module-permission check), đúng cơ chế
// /api/v1/public/widget/** của channel-service đang dùng.
//
// Help Center admin (rut gon) -- knowledge-helpcenter-admin-plan-v0.1.md §4
// P3: ha mapping cua lop xuong dung {tenantId} (thay vi co dinh hau to
// /contents) de bu them /settings, /categories -- 2 duong dan /contents cu
// giu NGUYEN VEN, khong doi.
@RestController
@RequestMapping("/api/v1/knowledge/public/{tenantId}")
public class KnowledgePublicContentController {
    private final KnowledgePublicContentService publicContentService;

    public KnowledgePublicContentController(KnowledgePublicContentService publicContentService) {
        this.publicContentService = publicContentService;
    }

    @GetMapping("/contents")
    public ResponseEntity<List<PublicContentResponse>> listPublicContent(@PathVariable String tenantId) {
        return ResponseEntity.ok(publicContentService.listPublicContent(tenantId));
    }

    @GetMapping("/contents/{id}")
    public ResponseEntity<PublicContentResponse> getPublicContent(@PathVariable String tenantId,
            @PathVariable String id) {
        return ResponseEntity.ok(publicContentService.getPublicContent(tenantId, id));
    }

    @GetMapping("/settings")
    public ResponseEntity<PublicHelpCenterSettingsResponse> getPublicSettings(@PathVariable String tenantId) {
        return ResponseEntity.ok(publicContentService.getPublicSettings(tenantId));
    }

    @GetMapping("/categories")
    public ResponseEntity<List<HelpCenterCategoryResponse>> listPublicCategories(@PathVariable String tenantId) {
        return ResponseEntity.ok(publicContentService.listPublicCategories(tenantId));
    }
}
