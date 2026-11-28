package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.dto.zalobot.ZaloBotUpdate;
import iuh.fit.channelservice.exception.InvalidWebhookSecretException;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.service.WebhookRateLimiter;
import iuh.fit.channelservice.service.ZaloBotService;
import iuh.fit.channelservice.util.FailureClassifier;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/v1/public/zalo-bot")
@RequiredArgsConstructor
@Slf4j
public class ZaloBotWebhookController {

    static final String SECRET_HEADER = "X-Bot-Api-Secret-Token";
    private static final int MAX_BODY_BYTES = 64 * 1024;

    private final ZaloBotService zaloBotService;
    private final WebhookRateLimiter rateLimiter;
    private final ObjectMapper objectMapper;

    @PostMapping("/webhook/{channelId}")
    public ResponseEntity<Void> receiveUpdate(
            @PathVariable String channelId,
            @RequestHeader(value = SECRET_HEADER, required = false) String secretToken,
            HttpServletRequest request) {

        if (request.getContentLength() > MAX_BODY_BYTES) {
            log.warn("Từ chối sự kiện Zalo Bot quá lớn cho channelId={}: {} byte", channelId,
                    request.getContentLength());
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).build();
        }

        TenantChannel channel;
        try {
            channel = zaloBotService.assertWebhookSecret(channelId, secretToken);
        } catch (InvalidWebhookSecretException e) {
            log.warn("Từ chối sự kiện Zalo Bot sai secret cho channelId={}", channelId);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        } catch (IllegalArgumentException e) {
            log.warn("Từ chối sự kiện Zalo Bot cho channelId={}: {}", channelId, e.getMessage());
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        } catch (Exception e) {
            if (FailureClassifier.isTransientFailure(e)) {
                log.warn("Chưa kiểm tra được secret Zalo Bot cho channelId={} do lỗi nhất thời: {}", channelId,
                        e.getMessage());
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
            }
            log.error("Lỗi không xác định khi kiểm tra secret Zalo Bot cho channelId={}: {}", channelId,
                    e.getMessage(), e);
            return ResponseEntity.ok().build();
        }

        if (!rateLimiter.tryAcquire("zalo_bot", channelId)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
        }

        String body;
        ZaloBotUpdate update;
        try {
            body = readBody(request);
            log.debug("Sự kiện Zalo Bot channelId={}: {}", channelId, body);
            update = objectMapper.readValue(body, ZaloBotUpdate.class);
            log.info("Nhận sự kiện Zalo Bot channelId={} event={} messageId={}", channelId,
                    update != null ? update.getEventName() : null,
                    update != null && update.getMessage() != null ? update.getMessage().getMessageId() : null);
        } catch (Exception e) {
            log.error("Không đọc được body sự kiện Zalo Bot cho channelId={}: {}", channelId, e.getMessage());
            return ResponseEntity.ok().build();
        }

        try {
            zaloBotService.handleUpdate(channel, update);
        } catch (Exception e) {
            log.error("Lỗi xử lý sự kiện Zalo Bot cho channelId={}: {}", channelId, e.getMessage(), e);
            zaloBotService.recordInboundFailure(channelId, e.getMessage());
            if (FailureClassifier.isTransientFailure(e)) {
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
            }
        }
        return ResponseEntity.ok().build();
    }

    private String readBody(HttpServletRequest request) throws IOException {
        try (InputStream in = request.getInputStream()) {
            byte[] body = in.readNBytes(MAX_BODY_BYTES);
            if (in.read() != -1) {
                throw new IOException("Body vượt quá " + MAX_BODY_BYTES + " byte");
            }
            return new String(body, StandardCharsets.UTF_8);
        }
    }
}
