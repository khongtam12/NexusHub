package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.config.ChannelMediaRoutes;
import iuh.fit.channelservice.dto.response.WidgetMediaResponse;
import iuh.fit.channelservice.service.ChannelKnowledgeMediaService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping(ChannelMediaRoutes.PUBLIC_MEDIA_PATH)
@RequiredArgsConstructor
public class PublicChannelMediaController {
    private final ChannelKnowledgeMediaService mediaService;

    @GetMapping("/{messageId}/{assetId}")
    public ResponseEntity<?> download(@PathVariable String messageId, @PathVariable String assetId,
            @RequestParam String tenantId, @RequestParam long expires, @RequestParam String signature) {
        try {
            WidgetMediaResponse media = mediaService.downloadSigned(tenantId, messageId, assetId, expires, signature);
            return ResponseEntity.ok().contentType(MediaType.parseMediaType(media.contentType()))
                    .cacheControl(CacheControl.maxAge(5, TimeUnit.MINUTES).cachePublic()).body(media.bytes());
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Media not found");
        }
    }
}
