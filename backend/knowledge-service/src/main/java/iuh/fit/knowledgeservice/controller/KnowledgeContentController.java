package iuh.fit.knowledgeservice.controller;

import iuh.fit.knowledgeservice.dto.request.BulkContentActionRequest;
import iuh.fit.knowledgeservice.dto.request.CreateContentRequest;
import iuh.fit.knowledgeservice.dto.request.CreateTranslationRequest;
import iuh.fit.knowledgeservice.dto.request.UpdateContentRequest;
import iuh.fit.knowledgeservice.dto.response.BulkActionResult;
import iuh.fit.knowledgeservice.dto.response.ContentResponse;
import iuh.fit.knowledgeservice.dto.response.ContentSummaryResponse;
import iuh.fit.knowledgeservice.dto.response.ContentVersionResponse;
import iuh.fit.knowledgeservice.dto.response.KnowledgePdfReadResponse;
import iuh.fit.knowledgeservice.dto.response.PageResponse;
import iuh.fit.knowledgeservice.dto.response.TagResponse;
import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.ContentSource;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.ReviewStatus;
import iuh.fit.knowledgeservice.service.KnowledgeContentBulkService;
import iuh.fit.knowledgeservice.service.KnowledgeContentService;
import iuh.fit.knowledgeservice.service.KnowledgeOriginalFileService;
import iuh.fit.knowledgeservice.service.KnowledgeTagService;
import iuh.fit.knowledgeservice.service.OriginalKnowledgeFile;
import iuh.fit.knowledgeservice.service.media.KnowledgePreviewImages;
import iuh.fit.knowledgeservice.service.media.MediaMirrorService;
import iuh.fit.knowledgeservice.service.media.KnowledgeArticleAttachments;
import iuh.fit.knowledgeservice.client.StorageServiceClient.KnowledgeImageRead;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api/v1/knowledge/contents")
public class KnowledgeContentController {
    private final KnowledgeContentService contentService;
    private final KnowledgeTagService tagService;
    private final KnowledgeContentBulkService bulkService;
    private final KnowledgeOriginalFileService originalFileService;
    private final KnowledgePreviewImages previewImages;
    private final MediaMirrorService mediaMirror;
    private final KnowledgeArticleAttachments articleAttachments;

    public KnowledgeContentController(KnowledgeContentService contentService, KnowledgeTagService tagService,
            KnowledgeContentBulkService bulkService, KnowledgeOriginalFileService originalFileService,
            KnowledgePreviewImages previewImages, MediaMirrorService mediaMirror,
            KnowledgeArticleAttachments articleAttachments) {
        this.contentService = contentService;
        this.tagService = tagService;
        this.bulkService = bulkService;
        this.originalFileService = originalFileService;
        this.previewImages = previewImages;
        this.mediaMirror = mediaMirror;
        this.articleAttachments = articleAttachments;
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
            @RequestParam(required = false) ContentSource source,
            @RequestParam(required = false) ContentSource sourceNot,
            @RequestParam(required = false) ReviewStatus reviewStatus,
            @RequestParam(required = false) String sourceId,
            @RequestParam(required = false) ConnectorKind connectorKind,
            @RequestParam(required = false) Boolean hasPendingChange,
            @RequestParam(required = false) Boolean qualityFlagged,
            @RequestParam(name = "tagId", required = false) List<String> tagIds,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ResponseEntity.ok(contentService.searchContent(
                tenantId, q, type, status, folderId, authorId, dateFrom, dateTo, finEnabled, copilotEnabled,
                helpcenterEnabled, locale, source, sourceNot, reviewStatus, sourceId, connectorKind,
                hasPendingChange, qualityFlagged, tagIds, page, size, sort));
    }

    @GetMapping("/{id}/versions")
    public ResponseEntity<List<ContentVersionResponse>> listVersions(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id) {
        return ResponseEntity.ok(contentService.listVersions(tenantId, id));
    }

    @PostMapping("/{id}/versions/{versionId}/restore")
    public ResponseEntity<ContentResponse> restoreVersion(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String userId, @PathVariable String id, @PathVariable String versionId) {
        return ResponseEntity.ok(contentService.restoreVersion(tenantId, id, versionId, userId));
    }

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

    public record PreviewImagesRequest(List<String> assetIds) {
    }

    public record ArticleImageUpload(String reference) {
    }

    public record ArticleVideoUpload(long size) {}

    @PostMapping("/{id}/videos/upload-url")
    public ResponseEntity<KnowledgeArticleAttachments.VideoUpload> startVideo(
            @RequestHeader("X-Tenant-Id") String tenantId, @RequestHeader("X-User-Id") String userId,
            @PathVariable String id, @RequestBody ArticleVideoUpload input) {
        if (userId.isBlank() || tenantId.isBlank()) return ResponseEntity.status(403).build();
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore())
                .body(articleAttachments.startVideo(tenantId, id, input.size()));
    }

    @PostMapping("/{id}/videos/{assetId}/complete")
    public ResponseEntity<ArticleImageUpload> completeVideo(
            @RequestHeader("X-Tenant-Id") String tenantId, @RequestHeader("X-User-Id") String userId,
            @PathVariable String id, @PathVariable String assetId) {
        if (userId.isBlank() || tenantId.isBlank()) return ResponseEntity.status(403).build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new ArticleImageUpload(articleAttachments.completeVideo(tenantId, id, assetId)));
    }

    @GetMapping("/{id}/videos/{assetId}/playback-url")
    public ResponseEntity<KnowledgePdfReadResponse> getVideoUrl(
            @RequestHeader("X-Tenant-Id") String tenantId, @RequestHeader("X-User-Id") String userId,
            @PathVariable String id, @PathVariable String assetId) {
        if (userId.isBlank() || tenantId.isBlank()) return ResponseEntity.status(403).build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(articleAttachments.videoUrl(tenantId, id, assetId));
    }

    @PostMapping(path = "/{id}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ArticleImageUpload> uploadAttachment(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String userId, @PathVariable String id,
            @RequestPart("file") MultipartFile file) throws IOException {
        if (userId.isBlank() || tenantId.isBlank()) return ResponseEntity.status(403).build();
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore())
                .body(new ArticleImageUpload(articleAttachments.upload(tenantId, id, file)));
    }

    @GetMapping("/{id}/attachments/{assetId}/download-url")
    public ResponseEntity<KnowledgePdfReadResponse> getAttachmentDownloadUrl(
            @RequestHeader("X-Tenant-Id") String tenantId, @RequestHeader("X-User-Id") String userId,
            @PathVariable String id, @PathVariable String assetId) {
        if (userId.isBlank() || tenantId.isBlank()) return ResponseEntity.status(403).build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(articleAttachments.downloadUrl(tenantId, id, assetId));
    }

    @PostMapping(path = "/{id}/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ArticleImageUpload> uploadImage(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String userId,
            @PathVariable String id,
            @RequestPart("file") MultipartFile file) throws IOException {
        if (userId.isBlank() || tenantId.isBlank()) return ResponseEntity.status(403).build();
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore())
                .body(new ArticleImageUpload(mediaMirror.uploadArticleImage(tenantId, id, file)));
    }

    @PostMapping("/{id}/preview-image-urls")
    public ResponseEntity<java.util.Map<String, KnowledgeImageRead>> getPreviewImageUrls(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String userId,
            @PathVariable String id,
            @RequestBody PreviewImagesRequest request) {
        if (userId.isBlank() || tenantId.isBlank()) return ResponseEntity.status(403).build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(previewImages.readUrls(tenantId, id, request.assetIds()));
    }

    @GetMapping("/{id}/original-file-url")
    public ResponseEntity<KnowledgePdfReadResponse> getOriginalFileUrl(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String userId,
            @PathVariable String id) {
        if (userId.isBlank() || tenantId.isBlank()) {
            return ResponseEntity.status(403).build();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(originalFileService.createReadUrl(tenantId, id));
    }

    @GetMapping("/{id}/original-file")
    public ResponseEntity<byte[]> getOriginalFile(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String id) {
        OriginalKnowledgeFile file = originalFileService.download(tenantId, id);
        String disposition = ContentDisposition.inline()
                .filename(file.fileName(), StandardCharsets.UTF_8)
                .build()
                .toString();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition)
                .cacheControl(CacheControl.maxAge(5, TimeUnit.MINUTES).cachePrivate())
                .body(file.bytes());
    }

    @PatchMapping("/{id}")
    public ResponseEntity<ContentResponse> updateContent(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String userId, @PathVariable String id,
            @RequestBody UpdateContentRequest request) {
        return ResponseEntity.ok(contentService.updateContent(tenantId, id, request, userId));
    }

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
