package iuh.fit.channelservice.client;

import iuh.fit.channelservice.dto.zalobot.ZaloBotApiResponse;
import iuh.fit.channelservice.dto.zalobot.ZaloBotInfo;
import iuh.fit.channelservice.dto.zalobot.ZaloBotSentMessage;
import iuh.fit.channelservice.dto.zalobot.ZaloBotWebhookInfo;
import iuh.fit.channelservice.exception.ZaloBotApiException;
import iuh.fit.channelservice.util.SecretMasker;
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

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class ZaloBotApiClient {

    static final int NOT_FOUND = 404;

    private final RestClient restClient;
    private final RestClient fileRestClient;
    private final String apiBaseUrl;

    public ZaloBotApiClient(
            @Value("${zalo-bot.api.base-url:https://bot-api.zaloplatforms.com}") String apiBaseUrl,
            @Value("${zalo-bot.api.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${zalo-bot.api.read-timeout-ms:15000}") int readTimeoutMs,
            @Value("${zalo-bot.api.file-read-timeout-ms:60000}") int fileReadTimeoutMs) {
        this.apiBaseUrl = apiBaseUrl.endsWith("/") ? apiBaseUrl.substring(0, apiBaseUrl.length() - 1) : apiBaseUrl;
        this.restClient = RestClient.builder().requestFactory(requestFactory(connectTimeoutMs, readTimeoutMs)).build();
        this.fileRestClient = RestClient.builder()
                .requestFactory(requestFactory(connectTimeoutMs, fileReadTimeoutMs))
                .build();
    }

    private static SimpleClientHttpRequestFactory requestFactory(int connectTimeoutMs, int readTimeoutMs) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(connectTimeoutMs));
        factory.setReadTimeout(Duration.ofMillis(readTimeoutMs));
        return factory;
    }

    public ZaloBotInfo getMe(String botToken) {
        return call(botToken, "getMe", Map.of(), new ParameterizedTypeReference<ZaloBotApiResponse<ZaloBotInfo>>() {
        }).getResult();
    }

    public ZaloBotWebhookInfo setWebhook(String botToken, String webhookUrl, String secretToken) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("url", webhookUrl);
        body.put("secret_token", secretToken);
        return call(botToken, "setWebhook", body,
                new ParameterizedTypeReference<ZaloBotApiResponse<ZaloBotWebhookInfo>>() {
                }).getResult();
    }

    public ZaloBotWebhookInfo getWebhookInfo(String botToken) {
        try {
            return call(botToken, "getWebhookInfo", Map.of(),
                    new ParameterizedTypeReference<ZaloBotApiResponse<ZaloBotWebhookInfo>>() {
                    }).getResult();
        } catch (ZaloBotApiException ex) {
            if (Integer.valueOf(NOT_FOUND).equals(ex.getZaloErrorCode())) {
                return null;
            }
            throw ex;
        }
    }

    public void deleteWebhook(String botToken) {
        call(botToken, "deleteWebhook", Map.of(), new ParameterizedTypeReference<ZaloBotApiResponse<Object>>() {
        });
    }

    public ZaloBotSentMessage sendMessage(String botToken, String chatId, String text) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("chat_id", chatId);
        body.put("text", text);
        return call(botToken, "sendMessage", body,
                new ParameterizedTypeReference<ZaloBotApiResponse<ZaloBotSentMessage>>() {
                }).getResult();
    }

    public ZaloBotSentMessage sendPhoto(String botToken, String chatId, byte[] bytes, String fileName,
            String mimeType, String caption) {
        MultiValueMap<String, Object> parts = new LinkedMultiValueMap<>();
        parts.add("chat_id", chatId);
        addCaption(parts, caption);
        parts.add("photo", filePart("photo", bytes, fileName, mimeType));
        return upload(botToken, "sendPhoto", parts);
    }

    public ZaloBotSentMessage sendFile(String botToken, String chatId, byte[] bytes, String fileName,
            String mimeType, String caption) {
        MultiValueMap<String, Object> parts = new LinkedMultiValueMap<>();
        parts.add("chat_id", chatId);
        parts.add("file_name", fileName);
        addCaption(parts, caption);
        parts.add("file", filePart("file", bytes, fileName, mimeType));
        return upload(botToken, "sendFile", parts);
    }

    private static void addCaption(MultiValueMap<String, Object> parts, String caption) {
        if (caption != null && !caption.isBlank()) {
            parts.add("caption", textPart(caption));
        }
    }

    private static HttpEntity<String> textPart(String value) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(new MediaType("text", "plain", java.nio.charset.StandardCharsets.UTF_8));
        return new HttpEntity<>(value, headers);
    }

    private ZaloBotSentMessage upload(String botToken, String method, MultiValueMap<String, Object> parts) {
        return execute(fileRestClient, botToken, method, MediaType.MULTIPART_FORM_DATA, parts,
                new ParameterizedTypeReference<ZaloBotApiResponse<ZaloBotSentMessage>>() {
                }).getResult();
    }

    private static HttpEntity<NamedByteArrayResource> filePart(String field, byte[] bytes, String fileName,
            String mimeType) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(mediaTypeOf(mimeType));
        headers.setContentDisposition(ContentDisposition.formData().name(field).filename(fileName).build());
        return new HttpEntity<>(new NamedByteArrayResource(bytes, fileName), headers);
    }

    private static MediaType mediaTypeOf(String mimeType) {
        try {
            return mimeType != null && !mimeType.isBlank() ? MediaType.parseMediaType(mimeType)
                    : MediaType.APPLICATION_OCTET_STREAM;
        } catch (InvalidMediaTypeException ex) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
    }

    private <T> ZaloBotApiResponse<T> call(String botToken, String method, Map<String, Object> body,
            ParameterizedTypeReference<ZaloBotApiResponse<T>> responseType) {
        return execute(restClient, botToken, method, MediaType.APPLICATION_JSON, body, responseType);
    }

    private <T> ZaloBotApiResponse<T> execute(RestClient client, String botToken, String method,
            MediaType contentType, Object body, ParameterizedTypeReference<ZaloBotApiResponse<T>> responseType) {
        if (botToken == null || botToken.isBlank()) {
            throw new ZaloBotApiException("Thiếu token của bot Zalo", (Integer) null);
        }
        ZaloBotApiResponse<T> response;
        try {
            response = client.post()
                    .uri(apiBaseUrl + "/bot" + botToken + "/" + method)
                    .contentType(contentType)
                    .body(body)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, (request, res) -> {
                    })
                    .body(responseType);
        } catch (RestClientException ex) {
            throw new ZaloBotApiException("Không gọi được Zalo Bot API (" + method + "): "
                    + SecretMasker.mask(ex.getMessage(), botToken), (Integer) null);
        }
        if (response == null) {
            throw new ZaloBotApiException("Zalo Bot API (" + method + ") trả về rỗng", (Integer) null);
        }
        if (!response.isOk()) {
            throw ZaloBotApiException.fromResponse(method, response.getErrorCode(), response.getDescription());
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
