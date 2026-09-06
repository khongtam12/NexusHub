package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.dto.request.WidgetMessageRequest;
import iuh.fit.channelservice.dto.response.ChannelResponse;
import iuh.fit.channelservice.dto.response.WidgetMessageResponse;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.service.ChannelService;
import iuh.fit.channelservice.service.WidgetPublicService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/public/widget")
@RequiredArgsConstructor
public class WidgetPublicController {

    private final ChannelService channelService;
    private final WidgetPublicService widgetPublicService;

    @GetMapping("/config/{channelId}")
    public ResponseEntity<?> getWidgetConfig(@PathVariable String channelId) {
        ChannelResponse channel = channelService.getChannelById(channelId);
        if (channel == null || channel.getChannelType() != ChannelType.WEB_WIDGET) {
            // Endpoint public: không tiết lộ cấu hình của kênh thuộc loại khác.
            return ResponseEntity.badRequest().body("Kênh kết nối web Widget không tồn tại");
        }
        Boolean isActive = channel.getIsActive();
        if (Boolean.FALSE.equals(isActive)) {
            return ResponseEntity.badRequest().body("Kênh đang ngưng hoạt động");
        }
        return ResponseEntity.ok(channel);
    }

    @PostMapping("/messages")
    public ResponseEntity<?> receiveWidgetMessage(@RequestBody WidgetMessageRequest request) {
        try {
            WidgetMessageResponse response = widgetPublicService.processWidgetMessage(request);
            return ResponseEntity.ok(response);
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
            @RequestParam(value = "beforeId", required = false) String beforeId) {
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
            widgetPublicService.toggleReaction(messageId, request);
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi thả cảm xúc: " + e.getMessage());
        }
    }

    @PostMapping("/presigned-url")
    public ResponseEntity<?> getWidgetPresignedUrl(@RequestBody iuh.fit.channelservice.dto.request.WidgetPresignedUrlRequest request) {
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