package iuh.fit.knowledgeservice.controller;

import iuh.fit.knowledgeservice.dto.request.BulkDismissGapSuggestionsRequest;
import iuh.fit.knowledgeservice.dto.request.CreateGapSuggestionRequest;
import iuh.fit.knowledgeservice.dto.request.MergeGapSuggestionRequest;
import iuh.fit.knowledgeservice.dto.request.PromoteGapSuggestionRequest;
import iuh.fit.knowledgeservice.dto.response.GapSuggestionResponse;
import iuh.fit.knowledgeservice.model.GapSuggestionStatus;
import iuh.fit.knowledgeservice.service.KnowledgeGapSuggestionService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
public class KnowledgeGapSuggestionController {
    private final KnowledgeGapSuggestionService gapSuggestionService;

    public KnowledgeGapSuggestionController(KnowledgeGapSuggestionService gapSuggestionService) {
        this.gapSuggestionService = gapSuggestionService;
    }

    // Nội bộ -- ai-service (job Epic 3, oracle test) gọi để ghi kết quả.
    // Không có route riêng ở api-gateway cho path "internal/**" (không lộ ra
    // ngoài), gọi thẳng host:port giống mọi hợp đồng service-to-service
    // khác trong hệ thống.
    @PostMapping("/api/v1/knowledge/internal/gap-suggestions")
    public ResponseEntity<GapSuggestionResponse> createSuggestion(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestBody CreateGapSuggestionRequest request) {
        return ResponseEntity.ok(gapSuggestionService.createSuggestion(tenantId, request));
    }

    // Nội bộ -- GĐ3: ai-service gộp cụm câu hỏi mới vào gợi ý NEW cùng chủ đề.
    @PostMapping("/api/v1/knowledge/internal/gap-suggestions/{id}/merge")
    public ResponseEntity<GapSuggestionResponse> mergeSuggestion(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id, @RequestBody MergeGapSuggestionRequest request) {
        return ResponseEntity.ok(gapSuggestionService.mergeSuggestion(tenantId, id, request));
    }

    // Epic 3.3 -- UI danh sách gợi ý, xếp hạng theo impact (service layer).
    @GetMapping("/api/v1/knowledge/gap-suggestions")
    public ResponseEntity<List<GapSuggestionResponse>> listSuggestions(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam(required = false) GapSuggestionStatus status) {
        return ResponseEntity.ok(gapSuggestionService.listSuggestions(tenantId, status));
    }

    @GetMapping("/api/v1/knowledge/gap-suggestions/count")
    public ResponseEntity<Map<String, Long>> countSuggestions(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam(required = false) GapSuggestionStatus status) {
        return ResponseEntity.ok(Map.of("count", gapSuggestionService.countSuggestions(tenantId, status)));
    }

    @PostMapping("/api/v1/knowledge/gap-suggestions/bulk-dismiss")
    public ResponseEntity<Map<String, Integer>> bulkDismiss(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestBody BulkDismissGapSuggestionsRequest request) {
        return ResponseEntity.ok(Map.of("dismissedCount", gapSuggestionService.bulkDismiss(tenantId, request.getIds())));
    }

    @PostMapping("/api/v1/knowledge/gap-suggestions/{id}/restore")
    public ResponseEntity<GapSuggestionResponse> restoreSuggestion(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id) {
        return ResponseEntity.ok(gapSuggestionService.restoreSuggestion(tenantId, id));
    }

    @PostMapping("/api/v1/knowledge/gap-suggestions/{id}/dismiss")
    public ResponseEntity<GapSuggestionResponse> dismissSuggestion(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id) {
        return ResponseEntity.ok(gapSuggestionService.dismissSuggestion(tenantId, id));
    }

    // Epic 3.4 (knowledge-frontend-plan-v0.1.md §1.3) -- tạo content draft từ
    // gợi ý + đánh dấu PROMOTED.
    @PostMapping("/api/v1/knowledge/gap-suggestions/{id}/promote")
    public ResponseEntity<GapSuggestionResponse> promoteSuggestion(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String userId, @PathVariable String id,
            @RequestBody(required = false) PromoteGapSuggestionRequest request) {
        String folderId = request != null ? request.getFolderId() : null;
        return ResponseEntity.ok(gapSuggestionService.promoteSuggestion(tenantId, userId, id, folderId));
    }
}
