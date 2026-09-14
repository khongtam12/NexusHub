package iuh.fit.knowledgeservice.service.media;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

@Slf4j
@Component
public class MediaUploader {

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(20))
            .build();

    public void putBytes(String presignedUrl, byte[] bytes, String contentType) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(presignedUrl))
                    .header("Content-Type", contentType)
                    .timeout(REQUEST_TIMEOUT)
                    .PUT(HttpRequest.BodyPublishers.ofByteArray(bytes))
                    .build();
            HttpResponse<Void> response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() >= 300) {
                throw new IllegalStateException("Upload S3 thất bại, HTTP " + response.statusCode());
            }
        } catch (IOException e) {
            throw new IllegalStateException("Upload S3 thất bại: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Upload S3 bị ngắt: " + e.getMessage(), e);
        }
    }
}
