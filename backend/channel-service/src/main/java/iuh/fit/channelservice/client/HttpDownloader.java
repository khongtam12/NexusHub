package iuh.fit.channelservice.client;

import iuh.fit.channelservice.dto.chat.MediaContent;
import iuh.fit.channelservice.exception.MediaTooLargeException;
import iuh.fit.channelservice.exception.MediaTransferException;
import iuh.fit.channelservice.util.MediaStreams;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

public class HttpDownloader {

    private final HttpClient httpClient;
    private final Duration readTimeout;

    public HttpDownloader(Duration connectTimeout, Duration readTimeout) {
        this.readTimeout = readTimeout;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public MediaContent download(URI uri, long maxBytes) {
        try {
            HttpResponse<InputStream> response = httpClient.send(HttpRequest.newBuilder(uri)
                    .timeout(readTimeout)
                    .GET()
                    .build(), HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                int status = response.statusCode();
                if (status < 200 || status >= 300) {
                    throw new MediaTransferException("Media download returned HTTP " + status, status);
                }
                long declaredSize = response.headers().firstValueAsLong("content-length").orElse(-1L);
                if (declaredSize > maxBytes) {
                    throw new MediaTooLargeException(maxBytes);
                }
                byte[] bytes = MediaStreams.readLimited(body, maxBytes);
                return new MediaContent(bytes, response.headers().firstValue("content-type").orElse(null));
            }
        } catch (IOException ex) {
            throw new MediaTransferException("Could not download media", ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new MediaTransferException("Media download was interrupted", ex);
        }
    }

    public void upload(URI uri, String contentType, byte[] bytes) {
        upload(uri, contentType, bytes, java.util.Map.of());
    }

    /**
     * PUT to a presigned URL with the headers the signature covers, such as {@code If-None-Match: *}.
     * Headers the HTTP client manages itself (Host, Content-Length) are skipped; it sets them from the request.
     */
    public void upload(URI uri, String contentType, byte[] bytes, java.util.Map<String, java.util.List<String>> signedHeaders) {
        try {
            HttpRequest.Builder request = HttpRequest.newBuilder(uri)
                    .timeout(readTimeout)
                    .header("Content-Type", contentType)
                    .PUT(HttpRequest.BodyPublishers.ofByteArray(bytes));
            if (signedHeaders != null) {
                signedHeaders.forEach((name, values) -> {
                    if (name == null || values == null || "host".equalsIgnoreCase(name)
                            || "content-length".equalsIgnoreCase(name) || "content-type".equalsIgnoreCase(name)) {
                        return;
                    }
                    values.forEach(value -> request.header(name, value));
                });
            }
            HttpResponse<Void> response = httpClient.send(request.build(), HttpResponse.BodyHandlers.discarding());
            int status = response.statusCode();
            if (status < 200 || status >= 300) {
                throw new MediaTransferException("Object storage upload returned HTTP " + status, status);
            }
        } catch (IOException ex) {
            throw new MediaTransferException("Could not upload media to object storage", ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new MediaTransferException("Media upload was interrupted", ex);
        }
    }
}
