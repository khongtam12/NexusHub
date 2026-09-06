package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.dto.telegram.TelegramUpdate;
import iuh.fit.channelservice.exception.InvalidWebhookSecretException;
import iuh.fit.channelservice.service.TelegramService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/public/telegram")
@RequiredArgsConstructor
@Slf4j
public class TelegramWebhookController {

    private final TelegramService telegramService;

    /**
     * Endpoint Telegram gọi mỗi khi có tin nhắn mới. Mỗi bot có URL riêng theo
     * channelId nên một tenant chạy nhiều bot vẫn tách bạch.
     *
     * Luôn trả 200 kể cả khi xử lý lỗi: Telegram sẽ retry liên tục và tự vô hiệu
     * webhook nếu nhận quá nhiều lỗi, làm hỏng cả kênh chỉ vì một tin nhắn lỗi.
     */
    @PostMapping("/webhook/{channelId}")
    public ResponseEntity<Void> receiveUpdate(
            @PathVariable String channelId,
            @RequestHeader(value = "X-Telegram-Bot-Api-Secret-Token", required = false) String secretToken,
            @RequestBody TelegramUpdate update) {
        try {
            telegramService.handleUpdate(channelId, update, secretToken);
        } catch (InvalidWebhookSecretException e) {
            // Endpoint này public: ai biết channelId cũng gọi được. Không ghi vào
            // trạng thái kênh, nếu không một request giả mạo là đủ để UI báo đỏ.
            log.warn("Từ chối update Telegram sai secret cho channelId={}", channelId);
        } catch (Exception e) {
            log.error("Lỗi xử lý update Telegram cho channelId={}: {}", channelId, e.getMessage(), e);
            // Telegram chỉ thấy 200 nên sẽ không báo lỗi gì; ghi lại vào kênh để
            // trang Settings nói được là tin nhắn đang rơi rụng ở đâu.
            telegramService.recordInboundFailure(channelId, e.getMessage());
        }
        return ResponseEntity.ok().build();
    }
}
