package iuh.fit.knowledgeservice.controller;

import iuh.fit.knowledgeservice.dto.response.HelpCenterCategoryResponse;
import iuh.fit.knowledgeservice.dto.response.PublicContentResponse;
import iuh.fit.knowledgeservice.dto.response.PublicHelpCenterSettingsResponse;
import iuh.fit.knowledgeservice.service.KnowledgePublicContentService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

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
