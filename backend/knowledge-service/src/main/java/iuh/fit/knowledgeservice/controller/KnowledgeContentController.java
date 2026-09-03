package iuh.fit.knowledgeservice.controller;

import iuh.fit.knowledgeservice.dto.request.BulkContentActionRequest;
import iuh.fit.knowledgeservice.dto.request.CreateContentRequest;
import iuh.fit.knowledgeservice.dto.request.CreateTranslationRequest;
import iuh.fit.knowledgeservice.dto.request.UpdateContentRequest;
import iuh.fit.knowledgeservice.dto.response.BulkActionResult;
import iuh.fit.knowledgeservice.dto.response.ContentResponse;
import iuh.fit.knowledgeservice.dto.response.ContentSummaryResponse;
import iuh.fit.knowledgeservice.dto.response.ContentVersionResponse;
import iuh.fit.knowledgeservice.dto.response.PageResponse;
import iuh.fit.knowledgeservice.dto.response.TagResponse;
import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.ContentSource;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.ReviewStatus;
import iuh.fit.knowledgeservice.service.KnowledgeContentBulkService;
import iuh.fit.knowledgeservice.service.KnowledgeContentService;
import iuh.fit.knowledgeservice.service.KnowledgeTagService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/v1/knowledge/contents")
public class KnowledgeContentController {
    private final KnowledgeContentService contentService;
    private final KnowledgeTagService tagService;
    private final KnowledgeContentBulkService bulkService;

    public KnowledgeContentController(KnowledgeContentService contentService, KnowledgeTagService tagService,
            KnowledgeContentBulkService bulkService) {
        this.contentService = contentService;
        this.tagService = tagService;
        this.bulkService = bulkService;
    }

    @PostMapping
    public ResponseEntity<ContentResponse> createContent(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String userId, @RequestBody CreateContentRequest request) {
        return ResponseEntity.ok(contentService.createContent(tenantId, userId, request));
    }

    @GetMapping
    public ResponseEntity<List<ContentSummaryResponse>> listContent(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam(required = false) String folderId) {
        return ResponseEntity.ok(contentService.listContent(tenantId, folderId));
    }

    // Epic 1.6 -- knowledge-api-contract-v0.1.md §1. Đứng trước /{id} trong
    // file (không ảnh hưởng routing -- Spring MVC luôn ưu tiên path literal
    // "/search" hơn path variable "/{id}") nhưng đặt gần nhau cho dễ đọc.
    @GetMapping("/search")
    public ResponseEntity<PageResponse<ContentSummaryResponse>> searchContent(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) ContentType type,
            @RequestParam(required = false) ContentStatus status,
            @RequestParam(required = false) String folderId,
            @RequestParam(required = false) String authorId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime dateTo,
            @RequestParam(required = false) Boolean finEnabled,
            @RequestParam(required = false) Boolean copilotEnabled,
            @RequestParam(required = false) Boolean helpcenterEnabled,
            @RequestParam(required = false) String locale,
            // F8 (knowledge-f8-source-content-visibility-plan-v0.1.md §2b) --
            // "source" lọc bằng, "sourceNot" lọc khác -- dùng riêng cho 2
            // bảng Articles/Documents ở knowledge-page.tsx.
            @RequestParam(required = false) ContentSource source,
            @RequestParam(required = false) ContentSource sourceNot,
            // Giai đoạn C4 (N12) -- dựng view "Cần duyệt" cho content import.
            @RequestParam(required = false) ReviewStatus reviewStatus,
            // Giai đoạn E -- E3 (đếm trước khi hỏi xoá) + E6 (liệt kê trang
            // đã crawl của 1 source).
            @RequestParam(required = false) String sourceId,
            // Giai đoạn B6 (knowledge-b6-source-origin-ui-plan-v0.1.md, D2) --
            // lọc theo LOẠI connector (WEBSITE_CRAWL/PDF_UPLOAD/GITHUB...),
            // khác sourceId ở trên (khớp đúng 1 source cụ thể).
            @RequestParam(required = false) ConnectorKind connectorKind,
            // Giai đoạn G0.3 (§DEC-1) -- filter đi kèm badge "N trang đã thay
            // đổi trên nguồn" ở trang chi tiết nguồn (E6).
            @RequestParam(required = false) Boolean hasPendingChange,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ResponseEntity.ok(contentService.searchContent(
                tenantId, q, type, status, folderId, authorId, dateFrom, dateTo, finEnabled, copilotEnabled,
                helpcenterEnabled, locale, source, sourceNot, reviewStatus, sourceId, connectorKind,
                hasPendingChange, page, size, sort));
    }

    // Epic 1.2 gap tìm thấy lúc làm frontend plan -- publishContent() ghi
    // version từ đầu, chưa từng có endpoint đọc (knowledge-frontend-plan-v0.1.md §1.2).
    @GetMapping("/{id}/versions")
    public ResponseEntity<List<ContentVersionResponse>> listVersions(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id) {
        return ResponseEntity.ok(contentService.listVersions(tenantId, id));
    }

    // Giai đoạn C6 (N10) -- versionId lấy từ listVersions() ở trên.
    @PostMapping("/{id}/versions/{versionId}/restore")
    public ResponseEntity<ContentResponse> restoreVersion(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String userId, @PathVariable String id, @PathVariable String versionId) {
        return ResponseEntity.ok(contentService.restoreVersion(tenantId, id, versionId, userId));
    }

    // Epic 1.7 -- knowledge-api-contract-v0.1.md §2.
    @PostMapping("/bulk")
    public ResponseEntity<BulkActionResult> bulkAction(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String userId, @RequestBody BulkContentActionRequest request) {
        return ResponseEntity.ok(bulkService.execute(tenantId, userId, request));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ContentResponse> getContent(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id) {
        return ResponseEntity.ok(contentService.getContent(tenantId, id));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<ContentResponse> updateContent(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String userId, @PathVariable String id,
            @RequestBody UpdateContentRequest request) {
        return ResponseEntity.ok(contentService.updateContent(tenantId, id, request, userId));
    }

    // Body tuỳ chọn: "Republish" (editor) truyền title/body sửa dở cùng lúc để
    // chỉ ghi 1 version PUBLISH thay vì updateContent() + publishContent() rời
    // nhau ra 2 version trùng nội dung -- xem comment ở service.
    @PostMapping("/{id}/publish")
    public ResponseEntity<ContentResponse> publishContent(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String userId, @PathVariable String id,
            @RequestBody(required = false) UpdateContentRequest request) {
        return ResponseEntity.ok(contentService.publishContent(tenantId, id, userId, request));
    }

    @PostMapping("/{id}/archive")
    public ResponseEntity<ContentResponse> archiveContent(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id) {
        return ResponseEntity.ok(contentService.archiveContent(tenantId, id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteContent(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id) {
        contentService.deleteContent(tenantId, id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/tags/{tagId}")
    public ResponseEntity<TagResponse> assignTag(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String userId, @PathVariable String id, @PathVariable String tagId) {
        return ResponseEntity.ok(tagService.assignTag(tenantId, id, tagId, userId));
    }

    @DeleteMapping("/{id}/tags/{tagId}")
    public ResponseEntity<Void> unassignTag(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id, @PathVariable String tagId) {
        tagService.unassignTag(tenantId, id, tagId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/tags")
    public ResponseEntity<List<TagResponse>> listTags(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id) {
        return ResponseEntity.ok(tagService.listTags(tenantId, id));
    }

    // Epic 1.9 -- knowledge-api-contract-v0.1.md §3.
    @PostMapping("/{id}/translations")
    public ResponseEntity<ContentResponse> createTranslation(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String userId, @PathVariable String id,
            @RequestBody CreateTranslationRequest request) {
        return ResponseEntity.ok(contentService.createTranslation(tenantId, userId, id, request));
    }

    @GetMapping("/{id}/translations")
    public ResponseEntity<List<ContentResponse>> listTranslations(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id) {
        return ResponseEntity.ok(contentService.listTranslations(tenantId, id));
    }
}
