package iuh.fit.channelservice.util;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Chat attachment allowlist (plan decision D4), kept in step with message-service
 * {@code internal/chatattachment/policy.go} and storage-service {@code ChatAttachmentPolicy}.
 */
public final class ChatUploadPolicy {

    private static final Map<String, List<String>> TYPES = Map.ofEntries(
            Map.entry("image/png", List.of("png")),
            Map.entry("image/jpeg", List.of("jpg", "jpeg")),
            Map.entry("image/webp", List.of("webp")),
            Map.entry("image/gif", List.of("gif")),
            Map.entry("application/pdf", List.of("pdf")),
            Map.entry("application/msword", List.of("doc")),
            Map.entry("application/vnd.openxmlformats-officedocument.wordprocessingml.document", List.of("docx")),
            Map.entry("application/vnd.ms-excel", List.of("xls", "csv")),
            Map.entry("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", List.of("xlsx")),
            Map.entry("application/vnd.ms-powerpoint", List.of("ppt")),
            Map.entry("application/vnd.openxmlformats-officedocument.presentationml.presentation", List.of("pptx")),
            Map.entry("application/vnd.oasis.opendocument.text", List.of("odt")),
            Map.entry("application/vnd.oasis.opendocument.spreadsheet", List.of("ods")),
            Map.entry("application/vnd.oasis.opendocument.presentation", List.of("odp")),
            Map.entry("application/rtf", List.of("rtf")),
            Map.entry("text/rtf", List.of("rtf")),
            Map.entry("text/plain", List.of("txt")),
            Map.entry("text/csv", List.of("csv")),
            Map.entry("application/zip", List.of("zip")),
            Map.entry("application/x-zip-compressed", List.of("zip")),
            Map.entry("application/vnd.rar", List.of("rar")),
            Map.entry("application/x-rar-compressed", List.of("rar")),
            Map.entry("application/x-7z-compressed", List.of("7z")),
            Map.entry("application/gzip", List.of("gz")),
            Map.entry("application/x-gzip", List.of("gz")),
            Map.entry("audio/mpeg", List.of("mp3")),
            Map.entry("audio/mp4", List.of("m4a", "mp4")),
            Map.entry("audio/x-m4a", List.of("m4a")),
            Map.entry("audio/aac", List.of("aac")),
            Map.entry("audio/wav", List.of("wav")),
            Map.entry("audio/x-wav", List.of("wav")),
            Map.entry("audio/ogg", List.of("ogg", "oga", "opus")),
            Map.entry("audio/webm", List.of("webm", "weba")),
            Map.entry("video/mp4", List.of("mp4")),
            Map.entry("video/quicktime", List.of("mov")),
            Map.entry("video/webm", List.of("webm")));

    /** Declared type when the client reports none or one that does not fit the extension. */
    private static final Map<String, String> TYPE_BY_EXTENSION = Map.ofEntries(
            Map.entry("png", "image/png"), Map.entry("jpg", "image/jpeg"), Map.entry("jpeg", "image/jpeg"),
            Map.entry("webp", "image/webp"), Map.entry("gif", "image/gif"), Map.entry("pdf", "application/pdf"),
            Map.entry("doc", "application/msword"),
            Map.entry("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            Map.entry("xls", "application/vnd.ms-excel"),
            Map.entry("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
            Map.entry("ppt", "application/vnd.ms-powerpoint"),
            Map.entry("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
            Map.entry("odt", "application/vnd.oasis.opendocument.text"),
            Map.entry("ods", "application/vnd.oasis.opendocument.spreadsheet"),
            Map.entry("odp", "application/vnd.oasis.opendocument.presentation"),
            Map.entry("rtf", "application/rtf"), Map.entry("txt", "text/plain"), Map.entry("csv", "text/csv"),
            Map.entry("zip", "application/zip"), Map.entry("rar", "application/vnd.rar"),
            Map.entry("7z", "application/x-7z-compressed"), Map.entry("gz", "application/gzip"),
            Map.entry("mp3", "audio/mpeg"), Map.entry("m4a", "audio/mp4"), Map.entry("aac", "audio/aac"),
            Map.entry("wav", "audio/wav"), Map.entry("ogg", "audio/ogg"), Map.entry("oga", "audio/ogg"),
            Map.entry("opus", "audio/ogg"), Map.entry("weba", "audio/webm"), Map.entry("mp4", "video/mp4"),
            Map.entry("mov", "video/quicktime"), Map.entry("webm", "video/webm"));

    private ChatUploadPolicy() {
    }

    static String extensionOf(String fileName) {
        if (fileName == null) {
            return "";
        }
        int dot = fileName.lastIndexOf('.');
        return dot > 0 && dot < fileName.length() - 1 ? fileName.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
    }

    /**
     * The MIME type to store for an upload, or {@code null} when the file may not be sent. The reported type
     * is kept when it fits the extension; otherwise the extension decides.
     */
    public static String resolveMime(String fileName, String reportedType) {
        String ext = extensionOf(fileName);
        if (ext.isEmpty()) {
            return null;
        }
        String reported = reportedType == null ? "" : reportedType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        List<String> allowed = TYPES.get(reported);
        if (allowed != null && allowed.contains(ext)) {
            return reported;
        }
        return TYPE_BY_EXTENSION.get(ext);
    }

    public static boolean isImage(String mime) {
        return mime != null && mime.startsWith("image/") && TYPES.containsKey(mime);
    }

    /** Exact match for the canonical MIME already validated and stored by message-service. */
    public static boolean isAllowedMime(String mime) {
        return mime != null && TYPES.containsKey(mime);
    }

    public static boolean supportsInstagramAttachment(String mime) {
        return isAllowedMime(mime) && (isImage(mime) || mime.startsWith("audio/")
                || mime.startsWith("video/") || "application/pdf".equals(mime));
    }
}
