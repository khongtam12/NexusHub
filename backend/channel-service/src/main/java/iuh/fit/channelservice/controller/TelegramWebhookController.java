package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.dto.telegram.TelegramUpdate;
import iuh.fit.channelservice.exception.InvalidWebhookSecretException;
import iuh.fit.channelservice.service.TelegramService;
import iuh.fit.channelservice.service.WebhookRateLimiter;
import iuh.fit.channelservice.util.FailureClassifier;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/v1/public/telegram")
@RequiredArgsConstructor
@Slf4j
public class TelegramWebhookController {

    private static final int MAX_BODY_BYTES = 64 * 1024;

    private final TelegramService telegramService;
    private final WebhookRateLimiter rateLimiter;
    private final ObjectMapper objectMapper;

    @PostMapping("/webhook/{channelId}")
    public ResponseEntity<Void> receiveUpdate(
            @PathVariable String channelId,
            @RequestHeader(value = "X-Telegram-Bot-Api-Secret-Token", required = false) String secretToken,
            HttpServletRequest request) {

        if (request.getContentLength() > MAX_BODY_BYTES) {
            log.warn("Từ chối update Telegram quá lớn cho channelId={}: {} byte",
                    channelId, request.getContentLength());
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).build();
        }

        try {
            telegramService.assertWebhookSecret(channelId, secretToken);
        } catch (InvalidWebhookSecretException e) {
            // Endpoint này public: ai biết channelId cũng gọi được. Không ghi vào
            // trạng thái kênh, nếu không một request giả mạo là đủ để UI báo đỏ.
            log.warn("Từ chối update Telegram sai secret cho channelId={}", channelId);
            return ResponseEntity.ok().build();
        } catch (IllegalArgumentException e) {
            log.warn("Từ chối update Telegram cho channelId={}: {}", channelId, e.getMessage());
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            if (FailureClassifier.isTransientFailure(e)) {
                log.warn("Chưa kiểm tra được secret cho channelId={} do lỗi nhất thời, xin Telegram gửi lại: {}",
                        channelId, e.getMessage());
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
            }
            log.error("Lỗi không xác định khi kiểm tra secret cho channelId={}: {}", channelId, e.getMessage(), e);
            return ResponseEntity.ok().build();
        }

        if (!rateLimiter.tryAcquire(channelId)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
        }

        TelegramUpdate update;
        try {
            update = objectMapper.readValue(readBody(request), TelegramUpdate.class);
        } catch (Exception e) {
            log.error("Không đọc được body update Telegram cho channelId={}: {}", channelId, e.getMessage());
            return ResponseEntity.ok().build();
        }

        try {
            telegramService.handleUpdate(channelId, update, secretToken);
        } catch (InvalidWebhookSecretException e) {
            log.warn("Từ chối update Telegram sai secret cho channelId={}", channelId);
        } catch (Exception e) {
            log.error("Lỗi xử lý update Telegram cho channelId={}: {}", channelId, e.getMessage(), e);
            telegramService.recordInboundFailure(channelId, e.getMessage());

            if (FailureClassifier.isTransientFailure(e)) {
                log.warn("Xin Telegram gửi lại update cho channelId={} do lỗi nhất thời", channelId);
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
