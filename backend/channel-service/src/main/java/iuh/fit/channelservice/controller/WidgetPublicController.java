package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.dto.request.WidgetMessageRequest;
import iuh.fit.channelservice.dto.response.ChannelResponse;
import iuh.fit.channelservice.dto.response.ChannelStatusResponse;
import iuh.fit.channelservice.dto.response.WidgetMessageResponse;
import iuh.fit.channelservice.dto.response.WidgetMediaResponse;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.service.ChannelService;
import iuh.fit.channelservice.service.TenantStatusGuard;
import iuh.fit.channelservice.service.WidgetPublicService;
import iuh.fit.channelservice.util.WidgetOriginPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api/v1/public/widget")
@RequiredArgsConstructor
public class WidgetPublicController {

    private final ChannelService channelService;
    private final WidgetPublicService widgetPublicService;
    private final TenantStatusGuard tenantStatusGuard;

    private static final String ORIGIN_HEADER = "Origin";
    private static final String ORIGIN_DENIED = "Widget không được phép chạy trên tên miền này";

    @GetMapping("/config/{channelId}")
    public ResponseEntity<?> getWidgetConfig(
            @PathVariable String channelId,
            @RequestHeader(value = ORIGIN_HEADER, required = false) String origin) {
        ChannelStatusResponse status = channelService.getChannelStatus(channelId);
        if (!Boolean.TRUE.equals(status.getCanSend())) {
            return ResponseEntity.badRequest().body(status.getReason());
        }

        ChannelResponse channel = channelService.getChannelById(channelId);
        if (channel == null || channel.getChannelType() != ChannelType.WEB_WIDGET) {
            return ResponseEntity.badRequest().body("Kênh kết nối web Widget không tồn tại");
        }
        if (!tenantStatusGuard.isTenantActive(channel.getTenantId())) {
            return ResponseEntity.badRequest().body("Kênh kết nối web Widget không tồn tại");
        }
        if (!WidgetOriginPolicy.isAllowed(channel.getConfig(), origin)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ORIGIN_DENIED);
        }
        return ResponseEntity.ok(channel);
    }

    @PostMapping("/messages")
    public ResponseEntity<?> receiveWidgetMessage(
            @RequestBody WidgetMessageRequest request,
            @RequestHeader(value = ORIGIN_HEADER, required = false) String origin) {
        if (!widgetPublicService.isOriginAllowed(request.getChannelId(), origin)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ORIGIN_DENIED);
        }
        try {
            WidgetMessageResponse response = widgetPublicService.processWidgetMessage(request);
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
        } catch (IllegalStateException | IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi hệ thống: " + e.getMessage());
        }
    }

    @GetMapping("/messages/{channelId}/{guestId}")
    public ResponseEntity<?> getWidgetMessages(
            @PathVariable String channelId,
            @PathVariable String guestId,
            @RequestParam(value = "limit", required = false) Integer limit,
            @RequestParam(value = "beforeId", required = false) String beforeId,
            @RequestHeader(value = ORIGIN_HEADER, required = false) String origin) {
        if (!widgetPublicService.isOriginAllowed(channelId, origin)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ORIGIN_DENIED);
        }
        try {
            Object response = widgetPublicService.getWidgetMessages(channelId, guestId, limit, beforeId);
            return ResponseEntity.ok(response);
        } catch (IllegalStateException | IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi hệ thống: " + e.getMessage());
        }
    }

    @PostMapping("/messages/{messageId}/reactions")
    public ResponseEntity<?> toggleReaction(@PathVariable String messageId, @RequestBody Map<String, Object> request) {
        try {
            Object response = widgetPublicService.toggleReaction(messageId, request);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi thả cảm xúc: " + e.getMessage());
        }
    }

    @GetMapping("/messages/{messageId}/media/{assetId}")
    public ResponseEntity<?> getKnowledgeMedia(
            @PathVariable String messageId,
            @PathVariable String assetId,
            @RequestParam String channelId,
            @RequestParam String guestId) {
        try {
            WidgetMediaResponse media = widgetPublicService.getKnowledgeMedia(channelId, guestId, messageId, assetId);
            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType(media.contentType()))
                    .cacheControl(CacheControl.maxAge(5, TimeUnit.MINUTES).cachePrivate())
                    .body(media.bytes());
        } catch (IllegalStateException | IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Could not load media");
        }
    }

    @PostMapping("/presigned-url")
    public ResponseEntity<?> getWidgetPresignedUrl(
            @RequestBody iuh.fit.channelservice.dto.request.WidgetPresignedUrlRequest request,
            @RequestHeader(value = ORIGIN_HEADER, required = false) String origin) {
        if (!widgetPublicService.isOriginAllowed(request.getChannelId(), origin)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ORIGIN_DENIED);
        }
        try {
            Map<String, Object> response = widgetPublicService.generateWidgetPresignedUrl(request);
            return ResponseEntity.ok(response);
        } catch (IllegalStateException | IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi hệ thống khi tạo Presigned URL: " + e.getMessage());
        }
    }
}
