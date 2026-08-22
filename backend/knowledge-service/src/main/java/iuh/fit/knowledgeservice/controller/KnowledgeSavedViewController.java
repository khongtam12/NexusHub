package iuh.fit.knowledgeservice.controller;

import iuh.fit.knowledgeservice.dto.request.CreateSavedViewRequest;
import iuh.fit.knowledgeservice.dto.response.SavedViewResponse;
import iuh.fit.knowledgeservice.service.KnowledgeSavedViewService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/knowledge/saved-views")
public class KnowledgeSavedViewController {
    private final KnowledgeSavedViewService savedViewService;

    public KnowledgeSavedViewController(KnowledgeSavedViewService savedViewService) {
        this.savedViewService = savedViewService;
    }

    @PostMapping
    public ResponseEntity<SavedViewResponse> createSavedView(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String userId, @RequestBody CreateSavedViewRequest request) {
        return ResponseEntity.ok(savedViewService.createSavedView(tenantId, userId, request));
    }

    @GetMapping
    public ResponseEntity<List<SavedViewResponse>> listSavedViews(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String userId) {
        return ResponseEntity.ok(savedViewService.listSavedViews(tenantId, userId));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteSavedView(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String userId, @PathVariable String id) {
        savedViewService.deleteSavedView(tenantId, userId, id);
        return ResponseEntity.noContent().build();
    }
}
