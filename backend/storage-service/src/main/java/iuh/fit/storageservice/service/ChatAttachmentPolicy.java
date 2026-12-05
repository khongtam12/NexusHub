package iuh.fit.storageservice.service;

import java.net.URLEncoder;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Outer bounds for chat attachments in the private bucket (plan decisions D4, D5). Callers may apply
 * stricter rules of their own; message-service, for example, still decides which types agents may send.
 */
public final class ChatAttachmentPolicy {

    public static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;
    public static final long MAX_FILE_BYTES = 25L * 1024 * 1024;
    /** Upper bound for the internal byte download used by Telegram, Zalo Bot and email. */
    public static final long MAX_DOWNLOAD_BYTES = 50L * 1024 * 1024;

    public static final Duration DEFAULT_READ_TTL = Duration.ofMinutes(5);
    public static final Duration MIN_READ_TTL = Duration.ofMinutes(1);
    public static final Duration MAX_READ_TTL = Duration.ofMinutes(10);

    private static final Set<String> IMAGE_TYPES = Set.of("image/png", "image/jpeg", "image/webp", "image/gif");

    private static final Set<String> FILE_TYPES = Set.of(
            "application/pdf",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/vnd.oasis.opendocument.text",
            "application/vnd.oasis.opendocument.spreadsheet",
            "application/vnd.oasis.opendocument.presentation",
            "application/rtf", "text/rtf", "text/plain", "text/csv",
            "application/zip", "application/x-zip-compressed",
            "application/vnd.rar", "application/x-rar-compressed",
            "application/x-7z-compressed", "application/gzip", "application/x-gzip",
            "audio/mpeg", "audio/mp4", "audio/x-m4a", "audio/aac", "audio/wav", "audio/x-wav",
            "audio/ogg", "audio/webm",
            "video/mp4", "video/quicktime", "video/webm",
            // Inbound channel media whose type the platform did not report. Always served as a download.
            "application/octet-stream");

    /** Types a browser may render from the bucket's origin without running script. */
    private static final Set<String> INLINE_TYPES = Set.of(
            "image/png", "image/jpeg", "image/webp", "image/gif", "application/pdf",
            "audio/mpeg", "audio/mp4", "audio/x-m4a", "audio/aac", "audio/wav", "audio/x-wav",
            "audio/ogg", "audio/webm", "video/mp4", "video/quicktime", "video/webm");

    private ChatAttachmentPolicy() {
    }

    /** Lower-cases and drops parameters such as {@code ; charset=utf-8}. */
    public static String normalize(String contentType) {
        if (contentType == null) {
            return null;
        }
        int semicolon = contentType.indexOf(';');
        String bare = semicolon >= 0 ? contentType.substring(0, semicolon) : contentType;
        return bare.trim().toLowerCase(Locale.ROOT);
    }

    public static boolean isAllowedUpload(String contentType) {
        String type = normalize(contentType);
        return type != null && (IMAGE_TYPES.contains(type) || FILE_TYPES.contains(type));
    }

    public static long maxUploadBytes(String contentType) {
        return IMAGE_TYPES.contains(normalize(contentType)) ? MAX_IMAGE_BYTES : MAX_FILE_BYTES;
    }

    /** Rejects unknown types and declared sizes over the limit. A missing size is checked after upload. */
    public static String requireUpload(String contentType, Long size) {
        if (!isAllowedUpload(contentType)) {
            throw new IllegalArgumentException("Unsupported chat attachment content type");
        }
        if (size != null && (size <= 0 || size > maxUploadBytes(contentType))) {
            throw new IllegalArgumentException("Chat attachment size is outside the allowed range");
        }
        return normalize(contentType);
    }

    public static Duration readTtl(Integer ttlSeconds) {
        if (ttlSeconds == null) {
            return DEFAULT_READ_TTL;
        }
        Duration requested = Duration.ofSeconds(ttlSeconds);
        if (requested.compareTo(MIN_READ_TTL) < 0 || requested.compareTo(MAX_READ_TTL) > 0) {
            throw new IllegalArgumentException("Read URL lifetime is outside the allowed range");
        }
        return requested;
    }

    /**
     * Response type the signed URL forces. Anything outside the allowlist, such as HTML or SVG, is served
     * as {@code application/octet-stream} so the bucket never renders active content.
     */
    public static String responseContentType(String contentType) {
        String type = normalize(contentType);
        return type != null && isAllowedUpload(type) ? type : "application/octet-stream";
    }

    /**
     * Inline only for types in {@link #INLINE_TYPES}; every other type is forced to download, whatever the
     * caller asked for.
     */
    public static String contentDisposition(String requested, String responseContentType, String fileName) {
        boolean wantsInline = requested == null ? INLINE_TYPES.contains(responseContentType)
                : "inline".equalsIgnoreCase(requested);
        if (requested != null && !"inline".equalsIgnoreCase(requested) && !"attachment".equalsIgnoreCase(requested)) {
            throw new IllegalArgumentException("Unsupported content disposition");
        }
        String kind = wantsInline && INLINE_TYPES.contains(responseContentType) ? "inline" : "attachment";
        return dispositionHeader(kind, fileName);
    }

    /**
     * A {@code Content-Disposition} value for an already-decided {@code kind} ({@code inline} or
     * {@code attachment}), with the file name in both an ASCII fallback and RFC 5987 encoded form.
     */
    public static String dispositionHeader(String kind, String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return kind;
        }
        String trimmed = fileName.strip();
        if (trimmed.length() > 200) {
            trimmed = trimmed.substring(trimmed.length() - 200);
        }
        String ascii = trimmed.replaceAll("[^A-Za-z0-9._ -]", "_");
        String encoded = URLEncoder.encode(trimmed, UTF_8).replace("+", "%20");
        return kind + "; filename=\"" + ascii + "\"; filename*=UTF-8''" + encoded;
    }
}
