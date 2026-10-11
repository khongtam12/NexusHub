package iuh.fit.channelservice.client;

import iuh.fit.channelservice.dto.telegram.TelegramApiResponse;
import iuh.fit.channelservice.dto.telegram.TelegramMessage;
import iuh.fit.channelservice.dto.telegram.TelegramUser;
import iuh.fit.channelservice.dto.telegram.TelegramWebhookInfo;
import iuh.fit.channelservice.exception.TelegramApiException;
import iuh.fit.channelservice.util.SecretMasker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Bọc Telegram Bot API. Không dùng Feign vì base URL chứa bot token, khác nhau
 * theo từng kênh, trong khi Feign cần URL cố định lúc khởi tạo bean.
 */
@Component
@Slf4j
public class TelegramApiClient {

    private final RestClient restClient;
    private final String apiBaseUrl;

    public TelegramApiClient(
            @Value("${telegram.api.base-url:https://api.telegram.org}") String apiBaseUrl,
            @Value("${telegram.api.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${telegram.api.read-timeout-ms:10000}") int readTimeoutMs) {
        this.apiBaseUrl = apiBaseUrl;

        // Không đặt timeout thì một lần Telegram treo sẽ giữ luôn thread của webhook
        // hoặc của Redis listener.
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(connectTimeoutMs));
        requestFactory.setReadTimeout(Duration.ofMillis(readTimeoutMs));

        this.restClient = RestClient.builder()
                .requestFactory(requestFactory)
                .build();
    }

    /** Xác thực token và lấy thông tin bot (dùng khi tạo/sửa kênh). */
    public TelegramUser getMe(String botToken) {
        TelegramApiResponse<TelegramUser> response = call(
                botToken, "getMe", Map.of(),
                new ParameterizedTypeReference<TelegramApiResponse<TelegramUser>>() {
                });
        return response.getResult();
    }

    /**
     * Đăng ký URL webhook cho bot. Telegram bắt buộc URL là HTTPS công khai.
     * {@code secretToken} sẽ được Telegram gửi lại trong header
     * {@code X-Telegram-Bot-Api-Secret-Token} ở mỗi lần gọi webhook, dùng để chặn
     * request giả mạo từ người biết được channelId.
     */
    public void setWebhook(String botToken, String webhookUrl, String secretToken, int maxConnections) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("url", webhookUrl);
        // Chỉ quan tâm tin nhắn thường, bỏ qua edited_message/callback_query...
        body.put("allowed_updates", new String[] { "message" });
        if (secretToken != null && !secretToken.isBlank()) {
            body.put("secret_token", secretToken);
        }
        if (maxConnections >= 1 && maxConnections <= 100) {
            body.put("max_connections", maxConnections);
        }
        call(botToken, "setWebhook", body, new ParameterizedTypeReference<TelegramApiResponse<Boolean>>() {
        });
    }

    /** Trạng thái webhook hiện tại của bot, kèm lỗi gần nhất nếu Telegram gọi hụt. */
    public TelegramWebhookInfo getWebhookInfo(String botToken) {
        TelegramApiResponse<TelegramWebhookInfo> response = call(
                botToken, "getWebhookInfo", Map.of(),
                new ParameterizedTypeReference<TelegramApiResponse<TelegramWebhookInfo>>() {
                });
        return response.getResult();
    }

    /** Gỡ webhook (khi xoá kênh hoặc đổi token). */
    public void deleteWebhook(String botToken) {
        call(botToken, "deleteWebhook", Map.of(), new ParameterizedTypeReference<TelegramApiResponse<Boolean>>() {
        });
    }

    /** Gửi tin nhắn text tới một chat. */
    public TelegramMessage sendMessage(String botToken, String chatId, String text, Long replyToMessageId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("chat_id", chatId);
        body.put("text", text);
        if (replyToMessageId != null) {
            body.put("reply_parameters", Map.of(
                    "message_id", replyToMessageId,
                    "allow_sending_without_reply", true));
        }
        TelegramApiResponse<TelegramMessage> response = call(
                botToken, "sendMessage", body,
                new ParameterizedTypeReference<TelegramApiResponse<TelegramMessage>>() {
                });
        return response.getResult();
    }

    private <T> TelegramApiResponse<T> call(String botToken, String method, Map<String, Object> body,
            ParameterizedTypeReference<TelegramApiResponse<T>> responseType) {
        if (botToken == null || botToken.isBlank()) {
            throw new TelegramApiException("Thiếu bot token của kênh Telegram", (Integer) null);
        }

        String url = apiBaseUrl + "/bot" + botToken + "/" + method;
        TelegramApiResponse<T> response;
        try {
            response = restClient.post()
                    .uri(url)
                    .body(body)
                    // Telegram trả lỗi nghiệp vụ kèm HTTP 4xx; tự đọc body để lấy
                    // description thay vì để RestClient ném exception trống nghĩa.
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (request, res) -> {
                    })
                    .body(responseType);
        } catch (RestClientException ex) {
            throw new TelegramApiException(
                    "Không gọi được Telegram API (" + method + "): "
                            + SecretMasker.mask(ex.getMessage(), botToken),
                    (Integer) null);
        }

        if (response == null) {
            throw new TelegramApiException("Telegram API (" + method + ") trả về rỗng", (Integer) null);
        }
        if (!response.isOk()) {
            String description = response.getDescription() != null ? response.getDescription() : "không rõ nguyên nhân";
            Integer retryAfter = response.getParameters() != null ? response.getParameters().getRetryAfter() : null;
            throw new TelegramApiException("Telegram từ chối yêu cầu " + method + ": " + description,
                    response.getErrorCode(), retryAfter);
        }
        return response;
    }
}
