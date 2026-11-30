package iuh.fit.channelservice.service;

import iuh.fit.channelservice.dto.chat.MediaStorageRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;

/**
 * Copies short-lived Messenger media URLs into the application's object storage.
 * Facebook attachment URLs must never be the only persisted copy of an inbound voice note.
 * Saving goes through {@link ChannelMediaStorage}, so it follows the same private-bucket switch as every
 * other channel.
 */
@Service
@Slf4j
public class FacebookMediaStorageService {

    private final ChannelMediaStorage mediaStorage;
    private final HttpClient httpClient;
    private final long maxBytes;
    private final Duration readTimeout;

    public FacebookMediaStorageService(ChannelMediaStorage mediaStorage,
            @Value("${facebook.media.max-bytes:26214400}") long maxBytes,
            @Value("${facebook.media.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${facebook.media.read-timeout-ms:30000}") int readTimeoutMs) {
        this.mediaStorage = mediaStorage;
        this.maxBytes = maxBytes;
        this.readTimeout = Duration.ofMillis(readTimeoutMs);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(connectTimeoutMs))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public StoredMedia copyAudio(String sourceUrl, String tenantId, String channelId, String messageId) {
        URI source = safeFacebookMediaUri(sourceUrl);
        try {
            HttpResponse<InputStream> download = httpClient.send(HttpRequest.newBuilder(source)
                    .timeout(readTimeout)
                    .GET()
                    .build(), HttpResponse.BodyHandlers.ofInputStream());
            if (download.statusCode() < 200 || download.statusCode() >= 300) {
                download.body().close();
                throw new IllegalStateException("Facebook media download returned HTTP " + download.statusCode());
            }
            long declaredSize = download.headers().firstValueAsLong("content-length").orElse(-1L);
            if (declaredSize > maxBytes) {
                download.body().close();
                throw new IllegalArgumentException("Facebook media exceeds configured size limit");
            }
            byte[] content;
            try (InputStream input = download.body()) {
                content = readLimited(input);
            }
            if (content == null || content.length == 0) {
                throw new IllegalStateException("Facebook media download was empty");
            }
            if (content.length > maxBytes) {
                throw new IllegalArgumentException("Facebook media exceeds configured size limit");
            }

            String contentType = normalizedAudioContentType(download.headers().firstValue("content-type").orElse(null));
            var stored = mediaStorage.storeBytes(content, contentType, new MediaStorageRequest("facebook", tenantId,
                    channelId, messageId, "voice" + extensionFor(contentType), contentType));
            return new StoredMedia(stored.fileUrl(), stored.storageKey(), stored.mimeType(), stored.size());
        } catch (IOException ex) {
            throw new IllegalStateException("Could not download Facebook audio", ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Facebook audio download was interrupted", ex);
        }
    }

    private URI safeFacebookMediaUri(String value) {
        try {
            URI uri = URI.create(value);
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
            boolean facebookHost = host.endsWith(".facebook.com") || host.endsWith(".fbcdn.net")
                    || host.endsWith(".fbsbx.com") || host.endsWith(".cdninstagram.com")
                    || host.endsWith(".instagram.com");
            if (!"https".equalsIgnoreCase(uri.getScheme()) || !facebookHost) {
                throw new IllegalArgumentException("Facebook media URL is not an allowed HTTPS Facebook host");
            }
            return uri;
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid Facebook media URL", ex);
        }
    }

    private String normalizedAudioContentType(String value) {
        String type = value == null ? "" : value.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        if (type.startsWith("audio/")) return type;
        if ("video/mp4".equals(type)) return "audio/mp4";
        return "audio/mpeg";
    }

    private byte[] readLimited(InputStream input) throws IOException {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            long total = 0;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > maxBytes) {
                    throw new IllegalArgumentException("Facebook media exceeds configured size limit");
                }
                output.write(buffer, 0, read);
            }
            return output.toByteArray();
        }
    }

    private String extensionFor(String contentType) {
        return switch (contentType) {
            case "audio/ogg" -> ".ogg";
            case "audio/mp4", "audio/x-m4a" -> ".m4a";
            case "audio/wav", "audio/x-wav" -> ".wav";
            case "audio/webm" -> ".webm";
            default -> ".mp3";
        };
    }

    public record StoredMedia(String fileUrl, String storageKey, String mimeType, long size) { }
}
