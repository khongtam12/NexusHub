package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.HttpDownloader;
import iuh.fit.channelservice.client.StorageClient;
import iuh.fit.channelservice.dto.chat.MediaContent;
import iuh.fit.channelservice.dto.chat.MediaStorageRequest;
import iuh.fit.channelservice.dto.chat.StoredMedia;
import iuh.fit.channelservice.exception.MediaTransferException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class ChannelMediaStorage {

    private static final String OCTET_STREAM = "application/octet-stream";
    private static final Pattern SAFE_EXTENSION = Pattern.compile("[a-z0-9]{1,10}");
    private static final Map<String, String> EXTENSIONS = Map.ofEntries(
            Map.entry("image/jpeg", ".jpg"),
            Map.entry("image/png", ".png"),
            Map.entry("image/webp", ".webp"),
            Map.entry("image/gif", ".gif"),
            Map.entry("video/mp4", ".mp4"),
            Map.entry("video/webm", ".webm"),
            Map.entry("video/quicktime", ".mov"),
            Map.entry("audio/ogg", ".ogg"),
            Map.entry("audio/mpeg", ".mp3"),
            Map.entry("audio/mp4", ".m4a"),
            Map.entry("audio/x-m4a", ".m4a"),
            Map.entry("audio/wav", ".wav"),
            Map.entry("audio/x-wav", ".wav"),
            Map.entry("audio/webm", ".webm"),
            Map.entry("application/pdf", ".pdf"),
            Map.entry("application/zip", ".zip"));

    private final StorageClient storageClient;
    private final HttpDownloader downloader;
    private final long maxDownloadBytes;
    private final long maxUploadBytes;
    private final List<String> allowedHosts;

    @Autowired
    public ChannelMediaStorage(StorageClient storageClient,
            @Value("${chat.media.max-download-bytes:26214400}") long maxDownloadBytes,
            @Value("${chat.media.max-upload-bytes:52428800}") long maxUploadBytes,
            @Value("${chat.media.allowed-hosts:.amazonaws.com}") String allowedHosts,
            @Value("${chat.media.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${chat.media.read-timeout-ms:30000}") int readTimeoutMs) {
        this(storageClient, new HttpDownloader(Duration.ofMillis(connectTimeoutMs), Duration.ofMillis(readTimeoutMs)),
                maxDownloadBytes, maxUploadBytes, splitHosts(allowedHosts));
    }

    public ChannelMediaStorage(StorageClient storageClient, HttpDownloader downloader, long maxDownloadBytes,
            long maxUploadBytes, List<String> allowedHosts) {
        this.storageClient = storageClient;
        this.downloader = downloader;
        this.maxDownloadBytes = maxDownloadBytes;
        this.maxUploadBytes = maxUploadBytes;
        this.allowedHosts = allowedHosts != null ? List.copyOf(allowedHosts) : List.of();
    }

    public StoredMedia store(MediaSource source, MediaStorageRequest request) {
        MediaContent content = source.open(maxDownloadBytes);
        byte[] bytes = content != null ? content.bytes() : null;
        if (bytes == null || bytes.length == 0) {
            throw new MediaTransferException("Media content is empty", 400);
        }
        String contentType = resolveContentType(content.contentType(), request.fallbackMimeType());
        String key = pathPart(request.platformKey()) + "/" + pathPart(request.tenantId()) + "/"
                + pathPart(request.channelId()) + "/" + pathPart(request.keyHint()) + "/"
                + UUID.randomUUID() + extensionFor(request.fileName(), contentType);

        Map<String, Object> presigned = storageClient.getPresignedUrl(key, contentType);
        String uploadUrl = requiredString(presigned, "uploadUrl");
        String fileUrl = requiredString(presigned, "fileUrl");
        downloader.upload(URI.create(uploadUrl), contentType, bytes);
        return new StoredMedia(fileUrl, key, contentType, bytes.length);
    }

    public MediaSource httpSource(String url, List<String> allowedHostSuffixes) {
        return new HttpMediaSource(downloader, url, allowedHostSuffixes);
    }

    public MediaContent fetchForUpload(String url) {
        return httpSource(url, allowedHosts).open(maxUploadBytes);
    }

    public long maxDownloadBytes() {
        return maxDownloadBytes;
    }

    public long maxUploadBytes() {
        return maxUploadBytes;
    }

    static String resolveContentType(String contentType, String fallbackMimeType) {
        String normalized = contentType == null ? "" : contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        boolean generic = normalized.isEmpty() || OCTET_STREAM.equals(normalized)
                || "binary/octet-stream".equals(normalized);
        if (!generic) {
            return normalized;
        }
        return fallbackMimeType != null && !fallbackMimeType.isBlank()
                ? fallbackMimeType.trim().toLowerCase(Locale.ROOT)
                : OCTET_STREAM;
    }

    static String extensionFor(String fileName, String contentType) {
        if (fileName != null) {
            int dot = fileName.lastIndexOf('.');
            if (dot >= 0 && dot < fileName.length() - 1) {
                String extension = fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
                if (SAFE_EXTENSION.matcher(extension).matches()) {
                    return "." + extension;
                }
            }
        }
        return EXTENSIONS.getOrDefault(contentType, "");
    }

    private static List<String> splitHosts(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(host -> !host.isEmpty())
                .toList();
    }

    private static String requiredString(Map<String, Object> values, String key) {
        Object value = values != null ? values.get(key) : null;
        if (value == null || String.valueOf(value).isBlank()) {
            throw new IllegalStateException("Storage service did not return " + key);
        }
        return String.valueOf(value);
    }

    private static String pathPart(String value) {
        return value == null || value.isBlank() ? "unknown" : value.replaceAll("[^a-zA-Z0-9_-]", "_");
    }
}
