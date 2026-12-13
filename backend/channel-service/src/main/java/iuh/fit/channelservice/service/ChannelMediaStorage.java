package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.HttpDownloader;
import iuh.fit.channelservice.client.StorageClient;
import iuh.fit.channelservice.dto.chat.MediaContent;
import iuh.fit.channelservice.dto.chat.MediaStorageRequest;
import iuh.fit.channelservice.dto.chat.StoredMedia;
import iuh.fit.channelservice.dto.event.MessageAttachmentEvent;
import iuh.fit.channelservice.exception.MediaTransferException;
import feign.FeignException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
@Slf4j
public class ChannelMediaStorage {

    private static final String OCTET_STREAM = "application/octet-stream";
    static final String PRIVATE_PREFIX = "chat/attachments/v2/";
    /** Pre-v2 agent uploads carry no tenant, so their key alone cannot prove which workspace owns them. */
    private static final Pattern TENANTLESS_LEGACY_KEY = Pattern.compile("chat/attachments/[0-9a-f-]{36}_[^/]+");
    private static final Set<String> DEFAULT_TOKENS = Set.of(
            "desk-internal-storage-token", "replace-with-a-long-random-service-token");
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
    private final String internalToken;
    private final boolean privateAttachments;
    private final ChannelKnowledgeMediaService knowledgeMedia;

    @Autowired
    public ChannelMediaStorage(StorageClient storageClient, ChannelKnowledgeMediaService knowledgeMedia,
            @Value("${chat.media.max-download-bytes:26214400}") long maxDownloadBytes,
            @Value("${chat.media.max-upload-bytes:52428800}") long maxUploadBytes,
            @Value("${chat.media.allowed-hosts:.amazonaws.com}") String allowedHosts,
            @Value("${chat.media.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${chat.media.read-timeout-ms:30000}") int readTimeoutMs,
            @Value("${STORAGE_INTERNAL_TOKEN:}") String internalToken,
            @Value("${CHAT_PRIVATE_ATTACHMENTS_ENABLED:false}") boolean privateAttachments) {
        this(storageClient, new HttpDownloader(Duration.ofMillis(connectTimeoutMs), Duration.ofMillis(readTimeoutMs)),
                maxDownloadBytes, maxUploadBytes, splitHosts(allowedHosts), internalToken, privateAttachments, knowledgeMedia);
    }

    public ChannelMediaStorage(StorageClient storageClient, HttpDownloader downloader, long maxDownloadBytes,
            long maxUploadBytes, List<String> allowedHosts) {
        this(storageClient, downloader, maxDownloadBytes, maxUploadBytes, allowedHosts, null, false);
    }

    public ChannelMediaStorage(StorageClient storageClient, HttpDownloader downloader, long maxDownloadBytes,
            long maxUploadBytes, List<String> allowedHosts, String internalToken, boolean privateAttachments) {
        this(storageClient, downloader, maxDownloadBytes, maxUploadBytes, allowedHosts, internalToken, privateAttachments, null);
    }

    ChannelMediaStorage(StorageClient storageClient, HttpDownloader downloader, long maxDownloadBytes,
            long maxUploadBytes, List<String> allowedHosts, String internalToken, boolean privateAttachments,
            ChannelKnowledgeMediaService knowledgeMedia) {
        this.storageClient = storageClient;
        this.knowledgeMedia = knowledgeMedia;
        this.downloader = downloader;
        this.maxDownloadBytes = maxDownloadBytes;
        this.maxUploadBytes = maxUploadBytes;
        this.allowedHosts = allowedHosts != null ? List.copyOf(allowedHosts) : List.of();
        this.internalToken = internalToken;
        boolean usableToken = internalToken != null && !internalToken.isBlank() && !DEFAULT_TOKENS.contains(internalToken);
        if (privateAttachments && !usableToken) {
            log.warn("CHAT_PRIVATE_ATTACHMENTS_ENABLED is set but STORAGE_INTERNAL_TOKEN is missing or a default; "
                    + "inbound media keeps the legacy public URL flow.");
        }
        this.privateAttachments = privateAttachments && usableToken;
    }

    /** True when inbound media is written to the private v2 namespace instead of a public URL. */
    public boolean privateAttachmentsEnabled() {
        return privateAttachments;
    }

    public StoredMedia store(MediaSource source, MediaStorageRequest request) {
        MediaContent content = source.open(maxDownloadBytes);
        byte[] bytes = content != null ? content.bytes() : null;
        if (bytes == null || bytes.length == 0) {
            throw new MediaTransferException("Media content is empty", 400);
        }
        return storeBytes(bytes, resolveContentType(content.contentType(), request.fallbackMimeType()), request);
    }

    /**
     * Saves already-downloaded media. With private attachments enabled the object goes to
     * {@code chat/attachments/v2/{tenant}/} and no URL is returned: readers ask message-service for a
     * short-lived link. Otherwise the legacy flow stores a permanent public URL.
     */
    public StoredMedia storeBytes(byte[] bytes, String contentType, MediaStorageRequest request) {
        if (bytes == null || bytes.length == 0) {
            throw new MediaTransferException("Media content is empty", 400);
        }
        if (privateAttachments) {
            return storePrivate(bytes, contentType, request);
        }
        String key = pathPart(request.platformKey()) + "/" + pathPart(request.tenantId()) + "/"
                + pathPart(request.channelId()) + "/" + pathPart(request.keyHint()) + "/"
                + UUID.randomUUID() + extensionFor(request.fileName(), contentType);

        Map<String, Object> presigned = storageClient.getPresignedUrl(key, contentType);
        String uploadUrl = requiredString(presigned, "uploadUrl");
        String fileUrl = requiredString(presigned, "fileUrl");
        downloader.upload(URI.create(uploadUrl), contentType, bytes);
        return new StoredMedia(fileUrl, key, contentType, bytes.length);
    }

    private StoredMedia storePrivate(byte[] bytes, String contentType, MediaStorageRequest request) {
        String fileName = privateFileName(request, contentType);
        StorageClient.PrivateChatUpload grant;
        String storedType = contentType;
        try {
            grant = storageClient.createPrivateChatUpload(internalToken, new StorageClient.PrivateChatUploadRequest(
                    request.tenantId(), fileName, contentType, (long) bytes.length));
        } catch (FeignException.BadRequest rejected) {
            // A type outside the storage allowlist, or an image over the image limit, is kept as a plain
            // download. Storage-service always serves octet-stream as an attachment, never inline.
            storedType = OCTET_STREAM;
            grant = storageClient.createPrivateChatUpload(internalToken, new StorageClient.PrivateChatUploadRequest(
                    request.tenantId(), fileName, OCTET_STREAM, (long) bytes.length));
        }
        if (grant == null || grant.key() == null || grant.uploadUrl() == null
                || !grant.key().startsWith(PRIVATE_PREFIX + request.tenantId() + "/")) {
            throw new IllegalStateException("Storage service returned an invalid private upload grant");
        }
        downloader.upload(URI.create(grant.uploadUrl()), storedType, bytes, grant.requiredHeaders());
        return new StoredMedia("", grant.key(), storedType, bytes.length);
    }

    private static String privateFileName(MediaStorageRequest request, String contentType) {
        String name = request.fileName();
        if (name == null || name.isBlank()) {
            name = pathPart(request.platformKey()) + "-media";
        }
        int dot = name.lastIndexOf('.');
        boolean hasExtension = dot > 0 && dot < name.length() - 1;
        return hasExtension ? name : name + extensionFor(null, contentType);
    }

    /**
     * Bytes of an attachment to upload to a channel (Telegram, Zalo Bot). A private v2 key is read through
     * storage-service; a legacy record keeps using its stored URL, which still works until migration.
     * A tenant-bound legacy key without a URL is read by key; storage-service checks the tenant.
     */
    public MediaContent fetchAttachment(String tenantId, MessageAttachmentEvent attachment) {
        if (attachment != null && attachment.getKnowledgeMediaRef() != null) {
            return knowledgeMedia.downloadForOutbound(tenantId, attachment.getKnowledgeMediaRef(), maxUploadBytes);
        }
        String key = attachment != null ? attachment.getStorageKey() : null;
        String fileUrl = attachment != null ? attachment.getFileUrl() : null;
        boolean privateKey = key != null && key.startsWith(PRIVATE_PREFIX);
        if (!privateKey && fileUrl != null && !fileUrl.isBlank()) {
            return fetchForUpload(fileUrl);
        }
        if (key == null || key.isBlank()) {
            throw new MediaTransferException("Tệp đính kèm không có storageKey hoặc fileUrl", 400);
        }
        if (!privateKey && TENANTLESS_LEGACY_KEY.matcher(key).matches()) {
            // Without its URL there is no stored evidence of which workspace owns this object.
            throw new MediaTransferException("Tệp đính kèm cũ không còn URL để tải", 400);
        }
        return fetchByKey(tenantId, key, !privateKey);
    }

    private static final java.util.regex.Pattern PUBLIC_ASSET_PATH = java.util.regex.Pattern.compile(
            "/public/assets/(public/(?:avatars|brand|widget)/[A-Za-z0-9_-]{1,64}/[0-9a-f-]{36}_[A-Za-z0-9_.-]{1,100})$");

    /**
     * An avatar or logo. URLs of the storage-service redirect endpoint ({@code .../public/assets/public/...})
     * point at our own gateway, which the download host allowlist rightly refuses, so they are read by key
     * through storage-service. Any other URL goes through the normal allowlisted download.
     */
    public MediaContent fetchImageAsset(String tenantId, String url) {
        String path;
        try {
            path = url == null ? null : java.net.URI.create(url.trim()).getPath();
        } catch (IllegalArgumentException e) {
            path = null;
        }
        var match = path == null ? null : PUBLIC_ASSET_PATH.matcher(path);
        if (match != null && match.find()) {
            return fetchByKey(tenantId, match.group(1), false);
        }
        return fetchForUpload(url);
    }

    public MediaContent fetchByKey(String tenantId, String key, boolean legacy) {
        if (internalToken == null || internalToken.isBlank() || DEFAULT_TOKENS.contains(internalToken)) {
            throw new MediaTransferException("Private chat storage token is not configured", 503);
        }
        try {
            var response = storageClient.getPrivateChatObject(internalToken, tenantId, key, legacy);
            byte[] bytes = response != null ? response.getBody() : null;
            if (bytes == null || bytes.length == 0) {
                throw new MediaTransferException("Tệp đính kèm rỗng", 404);
            }
            if (bytes.length > maxUploadBytes) {
                throw new MediaTransferException("Tệp đính kèm vượt quá giới hạn gửi", 413);
            }
            var type = response.getHeaders().getContentType();
            return new MediaContent(bytes, type != null ? type.toString() : null);
        } catch (FeignException ex) {
            // Never surface the request or response, which may contain the key or service token.
            int status = ex.status();
            throw new MediaTransferException("Không tải được tệp đính kèm từ kho lưu trữ (HTTP " + status + ")",
                    status == 400 || status == 404 ? 404 : 502);
        }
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

    static String outboundFileName(MessageAttachmentEvent attachment, String mimeType) {
        String name = attachment.getFileName();
        name = name == null || name.isBlank() ? "file" : name.trim();
        if (attachment.getKnowledgeMediaRef() == null) {
            return name;
        }
        // Knowledge labels are descriptive titles, not necessarily filenames.
        name = name.replaceAll("[\\p{Cntrl}/\\\\]", "_");
        String suffix = extensionFor(null, mimeType);
        return suffix.isEmpty() || name.toLowerCase(Locale.ROOT).endsWith(suffix) ? name : name + suffix;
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
