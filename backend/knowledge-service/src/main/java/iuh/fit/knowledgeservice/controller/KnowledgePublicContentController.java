package iuh.fit.knowledgeservice.controller;

import iuh.fit.knowledgeservice.dto.request.HelpCenterFeedbackRequest;
import iuh.fit.knowledgeservice.dto.response.HelpCenterCategoryResponse;
import iuh.fit.knowledgeservice.dto.response.PublicContentResponse;
import iuh.fit.knowledgeservice.dto.response.PublicHelpCenterSettingsResponse;
import iuh.fit.knowledgeservice.service.HelpCenterEngagementService;
import iuh.fit.knowledgeservice.service.KnowledgePublicContentService;
import iuh.fit.knowledgeservice.service.PublicRequestRateLimiter;
import iuh.fit.knowledgeservice.dto.response.KnowledgePdfReadResponse;
import iuh.fit.knowledgeservice.service.media.PublicArticleFiles;
import iuh.fit.knowledgeservice.service.media.PublicArticleImages;
import iuh.fit.knowledgeservice.client.StorageServiceClient.KnowledgeImageRead;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/knowledge/public/{tenantId}")
public class KnowledgePublicContentController {
    private final KnowledgePublicContentService publicContentService;
    private final HelpCenterEngagementService engagementService;
    private final PublicRequestRateLimiter rateLimiter;
    private final PublicArticleImages articleImages;
    private final PublicArticleFiles articleFiles;
    private final int trustedProxyHops;

    public KnowledgePublicContentController(KnowledgePublicContentService publicContentService,
            HelpCenterEngagementService engagementService, PublicRequestRateLimiter rateLimiter, PublicArticleImages articleImages,
            PublicArticleFiles articleFiles,
            @Value("${knowledge.help-center.trusted-proxy-hops:1}") int trustedProxyHops) {
        this.publicContentService = publicContentService;
        this.engagementService = engagementService;
        this.rateLimiter = rateLimiter;
        this.articleImages = articleImages;
        this.articleFiles = articleFiles;
        this.trustedProxyHops = trustedProxyHops;
    }

    @GetMapping("/contents")
    public ResponseEntity<List<PublicContentResponse>> listPublicContent(@PathVariable String tenantId,
            @RequestParam(name = "q", required = false) String query) {
        if (query != null) {
            return ResponseEntity.ok(publicContentService.searchPublicContent(tenantId, query));
        }
        return ResponseEntity.ok(publicContentService.listPublicContent(tenantId));
    }

    @GetMapping("/popular")
    public ResponseEntity<List<PublicContentResponse>> listPopularContent(@PathVariable String tenantId) {
        return ResponseEntity.ok(publicContentService.listPopularContent(tenantId));
    }

    @GetMapping("/contents/{id}")
    public ResponseEntity<PublicContentResponse> getPublicContent(@PathVariable String tenantId,
            @PathVariable String id) {
        PublicContentResponse content = publicContentService.getPublicContent(tenantId, id);
        PublicArticleFiles.PublicFiles files = articleFiles.describe(tenantId, id);
        content.setOriginalFile(files.originalFile());
        content.setAttachments(files.attachments());
        return ResponseEntity.ok(content);
    }

    @GetMapping("/contents/{id}/attachments/{assetId}/file-url")
    public ResponseEntity<KnowledgePdfReadResponse> getAttachmentFileUrl(@PathVariable String tenantId,
            @PathVariable String id, @PathVariable String assetId,
            @RequestParam(name = "mode", required = false) String mode, HttpServletRequest request) {
        if (!rateLimiter.tryAcquire(PublicRequestRateLimiter.Action.ARTICLE_FILES,
                ClientIp.of(request, trustedProxyHops))) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(articleFiles.attachmentUrl(tenantId, id, assetId, PublicArticleFiles.Mode.parse(mode)));
    }

    @GetMapping("/contents/{id}/original-file-url")
    public ResponseEntity<KnowledgePdfReadResponse> getOriginalFileUrl(@PathVariable String tenantId,
            @PathVariable String id, @RequestParam(name = "mode", required = false) String mode,
            HttpServletRequest request) {
        if (!rateLimiter.tryAcquire(PublicRequestRateLimiter.Action.ARTICLE_FILES,
                ClientIp.of(request, trustedProxyHops))) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(articleFiles.originalFileUrl(tenantId, id, PublicArticleFiles.Mode.parse(mode)));
    }

    public record ArticleImagesRequest(List<String> assetIds) {}

    @PostMapping("/contents/{id}/image-urls")
    public ResponseEntity<Map<String, KnowledgeImageRead>> getImageUrls(@PathVariable String tenantId,
            @PathVariable String id, @RequestBody ArticleImagesRequest body, HttpServletRequest request) {
        if (!rateLimiter.tryAcquire(PublicRequestRateLimiter.Action.ARTICLE_IMAGES,
                ClientIp.of(request, trustedProxyHops))) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(articleImages.readUrls(tenantId, id, body.assetIds()));
    }

    @PostMapping("/contents/{id}/view")
    public ResponseEntity<Void> recordView(@PathVariable String tenantId, @PathVariable String id,
            HttpServletRequest request) {
        if (BotUserAgent.matches(request)) {
            return ResponseEntity.noContent().build();
        }
        if (!rateLimiter.tryAcquire(PublicRequestRateLimiter.Action.VIEW, ClientIp.of(request, trustedProxyHops))) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
        }
        engagementService.recordView(tenantId, id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/contents/{id}/feedback")
    public ResponseEntity<Void> submitFeedback(@PathVariable String tenantId, @PathVariable String id,
            @RequestBody HelpCenterFeedbackRequest body, HttpServletRequest request) {
        if (!rateLimiter.tryAcquire(PublicRequestRateLimiter.Action.FEEDBACK, ClientIp.of(request, trustedProxyHops))) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
        }
        engagementService.submitFeedback(tenantId, id, body);
        return ResponseEntity.noContent().build();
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
