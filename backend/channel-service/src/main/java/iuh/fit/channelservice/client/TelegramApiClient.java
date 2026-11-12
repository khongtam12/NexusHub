package iuh.fit.channelservice.client;

import iuh.fit.channelservice.dto.chat.MediaContent;
import iuh.fit.channelservice.dto.telegram.TelegramApiResponse;
import iuh.fit.channelservice.dto.telegram.TelegramFileInfo;
import iuh.fit.channelservice.dto.telegram.TelegramMessage;
import iuh.fit.channelservice.dto.telegram.TelegramUser;
import iuh.fit.channelservice.dto.telegram.TelegramWebhookInfo;
import iuh.fit.channelservice.exception.TelegramApiException;
import iuh.fit.channelservice.util.SecretMasker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.URI;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bọc Telegram Bot API. Không dùng Feign vì base URL chứa bot token, khác nhau
 * theo từng kênh, trong khi Feign cần URL cố định lúc khởi tạo bean.
 */
@Component
@Slf4j
public class TelegramApiClient {

    public static final String UPDATE_MESSAGE = "message";
    public static final String UPDATE_MESSAGE_REACTION = "message_reaction";
    public static final List<String> ALLOWED_UPDATES = List.of(UPDATE_MESSAGE, UPDATE_MESSAGE_REACTION);

    private static final int DEFAULT_FILE_READ_TIMEOUT_MS = 60000;
    private static final String PROFILE_PHOTO_PART = "brand_logo";

    private final RestClient restClient;
    private final RestClient fileRestClient;
    private final String apiBaseUrl;
    private final HttpDownloader fileDownloader;

    public TelegramApiClient(String apiBaseUrl, int connectTimeoutMs, int readTimeoutMs) {
        this(apiBaseUrl, connectTimeoutMs, readTimeoutMs, DEFAULT_FILE_READ_TIMEOUT_MS);
    }

    @Autowired
    public TelegramApiClient(
            @Value("${telegram.api.base-url:https://api.telegram.org}") String apiBaseUrl,
            @Value("${telegram.api.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${telegram.api.read-timeout-ms:10000}") int readTimeoutMs,
            @Value("${telegram.api.file-read-timeout-ms:60000}") int fileReadTimeoutMs) {
        this.apiBaseUrl = apiBaseUrl;
        this.fileDownloader = new HttpDownloader(Duration.ofMillis(connectTimeoutMs),
                Duration.ofMillis(fileReadTimeoutMs));
        SimpleClientHttpRequestFactory fileRequestFactory = new SimpleClientHttpRequestFactory();
        fileRequestFactory.setConnectTimeout(Duration.ofMillis(connectTimeoutMs));
        fileRequestFactory.setReadTimeout(Duration.ofMillis(fileReadTimeoutMs));
        this.fileRestClient = RestClient.builder()
                .requestFactory(fileRequestFactory)
                .build();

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
        body.put("allowed_updates", ALLOWED_UPDATES);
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

    public void setMessageReaction(String botToken, String chatId, Long messageId, String emojiOrNull) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("chat_id", chatId);
        body.put("message_id", messageId);
        body.put("reaction", emojiOrNull == null ? List.of()
                : List.of(Map.of("type", "emoji", "emoji", emojiOrNull)));
        call(botToken, "setMessageReaction", body, new ParameterizedTypeReference<TelegramApiResponse<Boolean>>() {
        });
    }

    public void setMyName(String botToken, String name) {
        call(botToken, "setMyName", Map.of("name", name == null ? "" : name),
                new ParameterizedTypeReference<TelegramApiResponse<Boolean>>() {
                });
    }

    public void setMyProfilePhoto(String botToken, byte[] jpegBytes) {
        MultiValueMap<String, Object> parts = new LinkedMultiValueMap<>();
        parts.add("photo", "{\"type\":\"static\",\"photo\":\"attach://" + PROFILE_PHOTO_PART + "\"}");
        HttpHeaders fileHeaders = new HttpHeaders();
        fileHeaders.setContentType(MediaType.IMAGE_JPEG);
        fileHeaders.setContentDisposition(ContentDisposition.formData()
                .name(PROFILE_PHOTO_PART).filename(PROFILE_PHOTO_PART + ".jpg").build());
        parts.add(PROFILE_PHOTO_PART, new HttpEntity<>(
                new NamedByteArrayResource(jpegBytes, PROFILE_PHOTO_PART + ".jpg"), fileHeaders));
        execute(fileRestClient, botToken, "setMyProfilePhoto", MediaType.MULTIPART_FORM_DATA, parts,
                new ParameterizedTypeReference<TelegramApiResponse<Boolean>>() {
                });
    }

    public TelegramFileInfo getFile(String botToken, String fileId) {
        TelegramApiResponse<TelegramFileInfo> response = call(
                botToken, "getFile", Map.of("file_id", fileId),
                new ParameterizedTypeReference<TelegramApiResponse<TelegramFileInfo>>() {
                });
        return response.getResult();
    }

    public MediaContent downloadFile(String botToken, String filePath, long maxBytes) {
        if (botToken == null || botToken.isBlank()) {
            throw new TelegramApiException("Thiếu bot token của kênh Telegram", (Integer) null);
        }
        if (filePath == null || filePath.isBlank()) {
            throw new TelegramApiException("Telegram không trả về đường dẫn tệp", 400);
        }
        URI uri;
        try {
            uri = URI.create(apiBaseUrl + "/file/bot" + botToken + "/" + filePath);
        } catch (IllegalArgumentException ex) {
            throw new TelegramApiException("Đường dẫn tệp Telegram không hợp lệ", 400);
        }
        return fileDownloader.download(uri, maxBytes);
    }

    public TelegramMessage sendMedia(String botToken, String method, String field, String chatId, byte[] bytes,
            String fileName, String mimeType) {
        MultiValueMap<String, Object> parts = new LinkedMultiValueMap<>();
        parts.add("chat_id", chatId);
        HttpHeaders fileHeaders = new HttpHeaders();
        fileHeaders.setContentType(mediaTypeOf(mimeType));
        fileHeaders.setContentDisposition(ContentDisposition.formData().name(field).filename(fileName).build());
        parts.add(field, new HttpEntity<>(new NamedByteArrayResource(bytes, fileName), fileHeaders));
        TelegramApiResponse<TelegramMessage> response = execute(fileRestClient, botToken, method,
                MediaType.MULTIPART_FORM_DATA, parts,
                new ParameterizedTypeReference<TelegramApiResponse<TelegramMessage>>() {
                });
        return response.getResult();
    }

    private static MediaType mediaTypeOf(String mimeType) {
        try {
            return mimeType != null && !mimeType.isBlank() ? MediaType.parseMediaType(mimeType)
                    : MediaType.APPLICATION_OCTET_STREAM;
        } catch (InvalidMediaTypeException ex) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
    }

    private <T> TelegramApiResponse<T> call(String botToken, String method, Map<String, Object> body,
            ParameterizedTypeReference<TelegramApiResponse<T>> responseType) {
        return execute(restClient, botToken, method, MediaType.APPLICATION_JSON, body, responseType);
    }

    private <T> TelegramApiResponse<T> execute(RestClient client, String botToken, String method,
            MediaType contentType, Object body, ParameterizedTypeReference<TelegramApiResponse<T>> responseType) {
        if (botToken == null || botToken.isBlank()) {
            throw new TelegramApiException("Thiếu bot token của kênh Telegram", (Integer) null);
        }

        String url = apiBaseUrl + "/bot" + botToken + "/" + method;
        TelegramApiResponse<T> response;
        try {
            response = client.post()
                    .uri(url)
                    .contentType(contentType)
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

    private static final class NamedByteArrayResource extends ByteArrayResource {

        private final String fileName;

        private NamedByteArrayResource(byte[] bytes, String fileName) {
            super(bytes);
            this.fileName = fileName;
        }

        @Override
        public String getFilename() {
            return fileName;
        }
    }
}
