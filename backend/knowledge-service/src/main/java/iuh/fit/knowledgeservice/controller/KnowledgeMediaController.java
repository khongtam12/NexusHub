package iuh.fit.knowledgeservice.controller;

import iuh.fit.knowledgeservice.service.media.MediaDownload;
import iuh.fit.knowledgeservice.service.media.MediaMirrorService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.TimeUnit;

/** Tenant-authorized media proxy for Knowledge attachments and citations. */
@RestController
@RequestMapping("/api/v1/knowledge/media")
@RequiredArgsConstructor
public class KnowledgeMediaController {
    private final MediaMirrorService mediaMirrorService;

    @GetMapping("/{assetId}")
    public ResponseEntity<byte[]> getMedia(@RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable String assetId) {
        MediaDownload media = mediaMirrorService.downloadForTenant(tenantId, assetId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(media.contentType()))
                .cacheControl(CacheControl.maxAge(5, TimeUnit.MINUTES).cachePrivate())
                .body(media.bytes());
    }
}
