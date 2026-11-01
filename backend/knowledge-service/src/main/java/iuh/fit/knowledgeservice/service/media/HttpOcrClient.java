package iuh.fit.knowledgeservice.service.media;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Base64;

/** Adapter for a trusted internal OCR endpoint; no public image URL is sent. */
@Component
public class HttpOcrClient implements OcrClient {
    private final String baseUrl;
    // Keep this adapter compatible with the Jackson 2 API already used by the
    // knowledge connectors; Boot 4 does not auto-register this type as a bean.
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder().build();

    public HttpOcrClient(@Value("${app.ocr.base-url:}") String baseUrl) {
        this.baseUrl = baseUrl == null ? "" : baseUrl.replaceAll("/+$", "");
    }

    @Override
    public boolean isConfigured() {
        return !baseUrl.isBlank();
    }

    @Override
    public OcrResult extract(byte[] imageBytes, String contentType) throws Exception {
        String payload = objectMapper.writeValueAsString(java.util.Map.of(
                "imageBase64", Base64.getEncoder().encodeToString(imageBytes),
                "contentType", contentType));
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/v1/ocr"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("OCR provider returned HTTP " + response.statusCode());
        }
        JsonNode body = objectMapper.readTree(response.body());
        return new OcrResult(
                body.path("text").asText(""),
                body.hasNonNull("confidence") ? body.get("confidence").asDouble() : null,
                body.path("language").asText(null));
    }
}
