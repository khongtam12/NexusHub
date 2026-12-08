package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.client.WorkspaceClient;
import iuh.fit.channelservice.dto.request.WidgetMessageRequest;
import iuh.fit.channelservice.dto.response.ChannelResponse;
import iuh.fit.channelservice.dto.response.ChannelStatusResponse;
import iuh.fit.channelservice.dto.response.WidgetMessageResponse;
import iuh.fit.channelservice.dto.response.WidgetMediaResponse;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.service.ChannelService;
import iuh.fit.channelservice.service.TenantStatusGuard;
import iuh.fit.channelservice.service.WidgetPublicService;
import iuh.fit.channelservice.service.WidgetWriteRateLimiter;
import iuh.fit.channelservice.service.WidgetWriteRateLimiter.Operation;
import iuh.fit.channelservice.util.WidgetOriginPolicy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api/v1/public/widget")
@Slf4j
public class WidgetPublicController {

    private final ChannelService channelService;
    private final WidgetPublicService widgetPublicService;
    private final TenantStatusGuard tenantStatusGuard;
    private final WorkspaceClient workspaceClient;
    private final WidgetWriteRateLimiter writeRateLimiter;

    public WidgetPublicController(ChannelService channelService,
            WidgetPublicService widgetPublicService,
            TenantStatusGuard tenantStatusGuard,
            WorkspaceClient workspaceClient,
            WidgetWriteRateLimiter writeRateLimiter) {
        this.channelService = channelService;
        this.widgetPublicService = widgetPublicService;
        this.tenantStatusGuard = tenantStatusGuard;
        this.workspaceClient = workspaceClient;
        this.writeRateLimiter = writeRateLimiter;
    }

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
        channel.setAvailability(widgetPublicService.availability(channel.getTenantId(), channel.getId()));
        boolean showAttribution = true;
        try {
            Map<String, Object> wsSettings = workspaceClient.getWorkspaceSettings(channel.getTenantId());
            if (wsSettings != null && wsSettings.get("showAttribution") instanceof Boolean flag) {
                showAttribution = flag;
            }
        } catch (Exception e) {
            log.debug("Could not load showAttribution for tenant {}: {}", channel.getTenantId(), e.getMessage());
        }
        Map<String, Object> configWithFlags = new HashMap<>();
        if (channel.getConfig() != null) {
            configWithFlags.putAll(channel.getConfig());
        }
        configWithFlags.put("showAttribution", showAttribution);
        channel.setConfig(configWithFlags);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(channel);
    }

    @PostMapping("/session/{channelId}")
    public ResponseEntity<?> createWidgetSession(
            @PathVariable String channelId,
            @RequestHeader(value = ORIGIN_HEADER, required = false) String origin) {
        if (!widgetPublicService.isOriginAllowed(channelId, origin)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ORIGIN_DENIED);
        }
        try {
            var session = widgetPublicService.createVisitorSession(channelId);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of(
                    "guestId", session.guestId(),
                    "visitorToken", session.visitorToken(),
                    "expiresAt", session.expiresAt()));
        } catch (IllegalStateException | IllegalArgumentException e) {
            return publicError(HttpStatus.BAD_REQUEST, "WIDGET_SESSION_REJECTED", "The widget session could not be created.");
        } catch (Exception e) {
            return internalError("create widget session", e);
        }
    }

    public ResponseEntity<?> receiveWidgetMessage(WidgetMessageRequest request, String origin) {
        return receiveWidgetMessage(request, origin, null, null);
    }

    @PostMapping("/messages")
    public ResponseEntity<?> receiveWidgetMessage(
            @RequestBody WidgetMessageRequest request,
            @RequestHeader(value = ORIGIN_HEADER, required = false) String origin,
            @RequestHeader(value = "X-Widget-Visitor-Token", required = false) String visitorTokenHeader,
            @RequestHeader(value = "X-Widget-Session", required = false) UUID session) {
        if (!widgetPublicService.isOriginAllowed(request.getChannelId(), origin)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ORIGIN_DENIED);
        }
        if ((request.getVisitorToken() == null || request.getVisitorToken().isBlank())
                && visitorTokenHeader != null && !visitorTokenHeader.isBlank()) {
            request.setVisitorToken(visitorTokenHeader);
        }
        var access = widgetPublicService.access(request.getChannelId(), origin, request.getGuestId(), request.getVisitorToken(), session);
        var limited = checkWriteQuota(Operation.MESSAGE, request.getChannelId(), request.getGuestId());
        if (limited != null) return limited;
        try {
            WidgetMessageResponse response = widgetPublicService.processWidgetMessage(request, access);
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
        } catch (IllegalStateException | IllegalArgumentException e) {
            return publicError(HttpStatus.BAD_REQUEST, "WIDGET_MESSAGE_REJECTED", "The widget message could not be processed.");
        } catch (Exception e) {
            return internalError("receive widget message", e);
        }
    }

    @GetMapping("/messages/{channelId}/{guestId}")
    public ResponseEntity<?> getWidgetMessages(
            @PathVariable String channelId,
            @PathVariable String guestId,
            @RequestParam(value = "limit", required = false) Integer limit,
            @RequestParam(value = "beforeId", required = false) String beforeId,
            @RequestHeader(value = ORIGIN_HEADER, required = false) String origin,
            @RequestHeader(value = "X-Widget-Visitor-Token", required = false) String visitor,
            @RequestHeader(value = "X-Widget-Session", required = false) UUID session) {
        if (!widgetPublicService.isOriginAllowed(channelId, origin)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ORIGIN_DENIED);
        }
        var access = widgetPublicService.access(channelId, origin, guestId, visitor, session);
        try {
            Object response = widgetPublicService.getWidgetMessages(channelId, access.chatGuest(), limit, beforeId);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
        } catch (IllegalStateException | IllegalArgumentException e) {
            return publicError(HttpStatus.BAD_REQUEST, "WIDGET_HISTORY_REJECTED", "The widget history request is invalid.");
        } catch (Exception e) {
            return internalError("load widget messages", e);
        }
    }

    @PostMapping("/socket-ticket/{channelId}/{guestId}")
    public ResponseEntity<?> socketTicket(@PathVariable String channelId, @PathVariable String guestId,
            @RequestHeader(value = ORIGIN_HEADER, required = false) String origin,
            @RequestHeader("X-Widget-Visitor-Token") String visitor,
            @RequestHeader(value = "X-Widget-Session", required = false) UUID session) {
        var access = widgetPublicService.access(channelId, origin, guestId, visitor, session);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
                Map.of("ticket", widgetPublicService.socketTicket(channelId, origin, access)));
    }

    @PostMapping("/messages/{messageId}/reactions")
    public ResponseEntity<?> toggleReaction(@PathVariable String messageId,
            @RequestParam String channelId, @RequestParam String guestId,
            @RequestHeader(value = ORIGIN_HEADER, required = false) String origin,
            @RequestHeader("X-Widget-Visitor-Token") String visitor,
            @RequestHeader(value = "X-Widget-Session", required = false) UUID session,
            @RequestBody WidgetReaction request) {
        var access = widgetPublicService.access(channelId, origin, guestId, visitor, session);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(widgetPublicService.toggleReaction(channelId, access, messageId, request.emoji()));
    }

    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    public record WidgetReaction(String emoji) {}

    @GetMapping("/messages/{messageId}/media/{assetId}")
    public ResponseEntity<?> getKnowledgeMedia(
            @PathVariable String messageId,
            @PathVariable String assetId,
            @RequestParam String channelId,
            @RequestParam String guestId,
            @RequestHeader(value = ORIGIN_HEADER, required = false) String origin,
            @RequestHeader("X-Widget-Visitor-Token") String visitor,
            @RequestHeader(value = "X-Widget-Session", required = false) UUID session) {
        var access = widgetPublicService.access(channelId, origin, guestId, visitor, session);
        try {
            WidgetMediaResponse media = widgetPublicService.getKnowledgeMedia(channelId, access.chatGuest(), messageId, assetId);
            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType(media.contentType()))
                    .cacheControl(CacheControl.noStore())
                    .body(media.bytes());
        } catch (org.springframework.web.server.ResponseStatusException e) {
            throw e;
        } catch (IllegalStateException | IllegalArgumentException e) {
            return publicError(HttpStatus.NOT_FOUND, "WIDGET_MEDIA_NOT_FOUND", "The requested media is unavailable.");
        } catch (Exception e) {
            return internalError("load widget media", e);
        }
    }

    /**
     * Visitor file upload. The widget runs on customer domains that the private bucket's CORS rules do not
     * list, so the file goes through channel-service and the visitor gets back a token for its message.
     */
    @PostMapping(value = "/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> uploadWidgetAttachment(
            @RequestParam String channelId,
            @RequestParam String guestId,
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file,
            @RequestHeader(value = ORIGIN_HEADER, required = false) String origin,
            @RequestHeader("X-Widget-Visitor-Token") String visitor,
            @RequestHeader(value = "X-Widget-Session", required = false) UUID session) {
        if (!widgetPublicService.isOriginAllowed(channelId, origin)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ORIGIN_DENIED);
        }
        var access = widgetPublicService.access(channelId, origin, guestId, visitor, session);
        var limited = checkWriteQuota(Operation.ATTACHMENT, channelId, guestId);
        if (limited != null) return limited;
        try {
            var response = widgetPublicService.uploadAttachment(channelId, access, file.getOriginalFilename(),
                    file.getContentType(), file.getBytes());
            return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(response);
        } catch (IllegalStateException | IllegalArgumentException e) {
            return publicError(HttpStatus.BAD_REQUEST, "WIDGET_UPLOAD_REJECTED",
                    "This file cannot be sent. Images, PDF, Office, text, archive, audio and video files up to 10 MB are supported.");
        } catch (Exception e) {
            return internalError("upload widget attachment", e);
        }
    }

    /** Short-lived links for the files of a message in the visitor's own conversation. */
    @GetMapping("/messages/{messageId}/attachment-urls")
    public ResponseEntity<?> getWidgetAttachmentUrls(
            @PathVariable String messageId,
            @RequestParam String channelId,
            @RequestParam String guestId,
            @RequestHeader(value = ORIGIN_HEADER, required = false) String origin,
            @RequestHeader("X-Widget-Visitor-Token") String visitor,
            @RequestHeader(value = "X-Widget-Session", required = false) UUID session) {
        if (!widgetPublicService.isOriginAllowed(channelId, origin)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ORIGIN_DENIED);
        }
        var access = widgetPublicService.access(channelId, origin, guestId, visitor, session);
        try {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                    .body(Map.of("data", widgetPublicService.attachmentLinks(channelId, access, messageId)));
        } catch (IllegalStateException | IllegalArgumentException e) {
            return publicError(HttpStatus.NOT_FOUND, "WIDGET_ATTACHMENT_NOT_FOUND", "The requested files are unavailable.");
        } catch (Exception e) {
            return internalError("load widget attachment links", e);
        }
    }

    @PostMapping("/presigned-url")
    public ResponseEntity<?> getWidgetPresignedUrl(
            @RequestBody iuh.fit.channelservice.dto.request.WidgetPresignedUrlRequest request,
            @RequestHeader(value = ORIGIN_HEADER, required = false) String origin) {
        if (!widgetPublicService.isOriginAllowed(request.getChannelId(), origin)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ORIGIN_DENIED);
        }
        return publicError(HttpStatus.GONE, "WIDGET_UPLOAD_RETIRED", "Use the widget attachments endpoint.");
    }

    private ResponseEntity<Map<String, String>> internalError(String operation, Exception error) {
        String traceId = UUID.randomUUID().toString();
        log.error("Widget operation failed operation={} traceId={}", operation, traceId, error);
        return ResponseEntity.internalServerError().body(Map.of(
                "code", "INTERNAL_ERROR",
                "message", "An unexpected error occurred. Please try again.",
                "traceId", traceId));
    }

    private ResponseEntity<?> checkWriteQuota(Operation operation, String channelId, String verifiedGuestId) {
        try {
            long retry = writeRateLimiter.retryAfterSeconds(operation, channelId, verifiedGuestId);
            if (retry == 0) return null;
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .cacheControl(CacheControl.noStore())
                    .header(HttpHeaders.RETRY_AFTER, Long.toString(retry))
                    .body(Map.of("code", "RATE_LIMIT_EXCEEDED", "message", "Please wait before trying again.",
                            "traceId", UUID.randomUUID().toString()));
        } catch (DataAccessException | IllegalStateException e) {
            log.warn("Widget write rate limit unavailable operation={} error={}", operation, e.getClass().getSimpleName());
            return publicError(HttpStatus.SERVICE_UNAVAILABLE, "RATE_LIMIT_UNAVAILABLE", "Please try again shortly.");
        }
    }

    private ResponseEntity<Map<String, String>> publicError(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(Map.of(
                "code", code,
                "message", message,
                "traceId", UUID.randomUUID().toString()));
    }
}
