package iuh.fit.knowledgeservice.service.media;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Works out what an uploaded file really is from its bytes, never from the name the uploader chose, so a
 * renamed HTML page can never be served as a PDF a browser would open. Only formats browsers render safely
 * are recognised; everything else is {@link #OCTET_STREAM} and is only ever offered as a download.
 */
public final class FileTypeSniffer {

    public static final String OCTET_STREAM = "application/octet-stream";
    public static final String PDF = "application/pdf";
    public static final String TEXT = "text/plain; charset=utf-8";

    /** Types a browser may open inline. Kept in step with storage-service, which re-checks it. */
    public static final Set<String> PREVIEWABLE = Set.of(
            PDF, "image/png", "image/jpeg", "image/gif", "image/webp", TEXT);

    /** Extensions that run code when opened; refused as attachments because Help Center serves them publicly. */
    static final Set<String> BLOCKED_EXTENSIONS = Set.of(
            "exe", "msi", "bat", "cmd", "com", "scr", "ps1", "sh", "js", "vbs", "jar", "apk", "dll",
            "html", "htm", "svg", "xml", "hta");

    private static final Set<String> TEXT_EXTENSIONS = Set.of("txt");

    private static final Map<String, String> KIND_BY_EXTENSION = Map.ofEntries(
            Map.entry("pdf", "pdf"),
            Map.entry("doc", "doc"), Map.entry("docx", "doc"), Map.entry("odt", "doc"), Map.entry("rtf", "doc"),
            Map.entry("xls", "sheet"), Map.entry("xlsx", "sheet"), Map.entry("ods", "sheet"),
            Map.entry("csv", "sheet"),
            Map.entry("ppt", "slide"), Map.entry("pptx", "slide"), Map.entry("odp", "slide"),
            Map.entry("key", "slide"),
            Map.entry("png", "image"), Map.entry("jpg", "image"), Map.entry("jpeg", "image"),
            Map.entry("gif", "image"), Map.entry("webp", "image"), Map.entry("bmp", "image"),
            Map.entry("tif", "image"), Map.entry("tiff", "image"), Map.entry("heic", "image"),
            Map.entry("txt", "text"), Map.entry("md", "text"), Map.entry("log", "text"),
            Map.entry("zip", "archive"), Map.entry("rar", "archive"), Map.entry("7z", "archive"),
            Map.entry("tar", "archive"), Map.entry("gz", "archive"));

    private FileTypeSniffer() {
    }

    /** The real content type of {@code bytes}: a previewable type when recognised, otherwise octet-stream. */
    public static String detect(String fileName, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return OCTET_STREAM;
        }
        if (startsWith(bytes, "%PDF-".getBytes(StandardCharsets.US_ASCII))) {
            return PDF;
        }
        if (startsWith(bytes, new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'})) {
            return "image/png";
        }
        if (startsWith(bytes, new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF})) {
            return "image/jpeg";
        }
        if (startsWith(bytes, "GIF87a".getBytes(StandardCharsets.US_ASCII))
                || startsWith(bytes, "GIF89a".getBytes(StandardCharsets.US_ASCII))) {
            return "image/gif";
        }
        if (bytes.length >= 12 && startsWith(bytes, "RIFF".getBytes(StandardCharsets.US_ASCII))
                && Arrays.equals(Arrays.copyOfRange(bytes, 8, 12), "WEBP".getBytes(StandardCharsets.US_ASCII))) {
            return "image/webp";
        }
        if (TEXT_EXTENSIONS.contains(extension(fileName)) && isPlainUtf8Text(bytes)) {
            return TEXT;
        }
        return OCTET_STREAM;
    }

    public static boolean isPreviewable(String contentType) {
        return contentType != null && PREVIEWABLE.contains(contentType);
    }

    public static boolean isBlocked(String fileName) {
        return BLOCKED_EXTENSIONS.contains(extension(fileName));
    }

    /** Icon family for the file card: pdf, doc, sheet, slide, image, text, archive or other. Display only. */
    public static String kind(String fileName) {
        return KIND_BY_EXTENSION.getOrDefault(extension(fileName), "other");
    }

    /** Lower-case last extension, ignoring trailing dots and spaces Windows would strip ("a.exe. " is exe). */
    static String extension(String fileName) {
        if (fileName == null) {
            return "";
        }
        String name = fileName.replaceAll("[.\\s]+$", "");
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        int dot = name.lastIndexOf('.');
        return dot > slash && dot < name.length() - 1 ? name.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
    }

    private static boolean isPlainUtf8Text(byte[] bytes) {
        for (byte b : bytes) {
            if (b == 0) {
                return false;
            }
        }
        try {
            StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes));
            return true;
        } catch (CharacterCodingException e) {
            return false;
        }
    }

    private static boolean startsWith(byte[] bytes, byte[] prefix) {
        if (bytes.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (bytes[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }
}
