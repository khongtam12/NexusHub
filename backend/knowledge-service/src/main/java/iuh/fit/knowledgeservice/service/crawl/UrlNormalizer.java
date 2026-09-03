package iuh.fit.knowledgeservice.service.crawl;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

// Giai đoạn D2 (knowledge-w1-master-execution-plan-v1.0.md, §4.2 v0.1) --
// chuẩn hoá URL để crawler không đi vòng vô tận trên cùng một trang xuất
// hiện dưới nhiều dạng URL khác nhau (khác fragment, khác dấu "/" cuối,
// khác tham số theo dõi). Kết quả của hàm này là thứ dùng làm
// KnowledgeContent.external_ref, nên nó cũng quyết định "2 lần crawl có
// nhận ra cùng 1 trang hay không" -- sai ở đây là nhân đôi content.
public final class UrlNormalizer {
    private UrlNormalizer() {
    }

    // Tham số chỉ phục vụ đo lường quảng cáo, không đổi nội dung trang.
    private static final Set<String> TRACKING_PARAM_PREFIXES = Set.of("utm_");
    private static final Set<String> TRACKING_PARAMS = Set.of("fbclid", "gclid", "msclkid", "mc_eid", "igshid");

    // Đuôi chắc chắn không phải HTML -- bỏ qua sớm, không tốn 1 request để
    // rồi phát hiện qua Content-Type (vẫn kiểm tra Content-Type ở tầng fetch
    // cho các URL không lộ đuôi).
    private static final Set<String> NON_HTML_EXTENSIONS = Set.of(
            ".jpg", ".jpeg", ".png", ".gif", ".webp", ".svg", ".ico", ".bmp", ".tiff",
            ".css", ".js", ".mjs", ".json", ".xml", ".rss", ".atom",
            ".zip", ".tar", ".gz", ".rar", ".7z",
            ".mp4", ".webm", ".avi", ".mov", ".mp3", ".wav", ".ogg", ".flac",
            ".pdf", ".doc", ".docx", ".xls", ".xlsx", ".ppt", ".pptx",
            ".woff", ".woff2", ".ttf", ".eot", ".otf",
            ".exe", ".dmg", ".apk", ".iso");

    /**
     * Dạng chuẩn của URL, hoặc {@link Optional#empty()} nếu URL không hợp lệ
     * / không phải http(s). Không ném exception -- crawler gặp URL rác trong
     * trang là chuyện thường, bỏ qua chứ không làm hỏng cả run.
     */
    public static Optional<String> normalize(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return Optional.empty();
        }
        URI uri;
        try {
            uri = new URI(rawUrl.trim());
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            return Optional.empty();
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            return Optional.empty();
        }

        String path = uri.getPath() == null ? "" : uri.getPath();
        // Bỏ "/" cuối, TRỪ khi path chính là gốc "/" (bỏ nốt sẽ thành chuỗi
        // rỗng, khác hẳn về ngữ nghĩa khi ghép lại).
        if (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }

        String query = stripTrackingParams(uri.getQuery());

        StringBuilder sb = new StringBuilder();
        sb.append(scheme.toLowerCase(Locale.ROOT)).append("://").append(host.toLowerCase(Locale.ROOT));
        // Cổng mặc định không ghi vào dạng chuẩn -- http://a.com:80/x và
        // http://a.com/x là cùng một trang.
        int port = uri.getPort();
        if (port != -1 && !isDefaultPort(scheme, port)) {
            sb.append(':').append(port);
        }
        sb.append(path);
        if (query != null && !query.isBlank()) {
            sb.append('?').append(query);
        }
        // Fragment (#...) bị bỏ hoàn toàn -- cùng 1 tài liệu, khác chỗ cuộn.
        return Optional.of(sb.toString());
    }

    private static boolean isDefaultPort(String scheme, int port) {
        return ("http".equalsIgnoreCase(scheme) && port == 80)
                || ("https".equalsIgnoreCase(scheme) && port == 443);
    }

    private static String stripTrackingParams(String query) {
        if (query == null || query.isBlank()) {
            return null;
        }
        List<String> kept = new ArrayList<>();
        for (String pair : query.split("&")) {
            if (pair.isBlank()) {
                continue;
            }
            String key = pair.contains("=") ? pair.substring(0, pair.indexOf('=')) : pair;
            String lowerKey = key.toLowerCase(Locale.ROOT);
            boolean isTracking = TRACKING_PARAMS.contains(lowerKey)
                    || TRACKING_PARAM_PREFIXES.stream().anyMatch(lowerKey::startsWith);
            if (!isTracking) {
                kept.add(pair);
            }
        }
        // Giữ nguyên thứ tự tham số còn lại (không sắp xếp) -- một số site
        // thật sự phân biệt thứ tự, và việc sắp xếp không giúp gì thêm cho
        // mục tiêu chống trùng.
        return kept.isEmpty() ? null : String.join("&", kept);
    }

    /** {@code false} nếu đuôi file cho thấy chắc chắn không phải trang HTML. */
    public static boolean looksLikeHtmlUrl(String normalizedUrl) {
        try {
            String path = new URI(normalizedUrl).getPath();
            if (path == null || path.isBlank()) {
                return true;
            }
            String lower = path.toLowerCase(Locale.ROOT);
            int lastSlash = lower.lastIndexOf('/');
            String lastSegment = lastSlash >= 0 ? lower.substring(lastSlash + 1) : lower;
            int dot = lastSegment.lastIndexOf('.');
            if (dot < 0) {
                return true; // không có đuôi -> giả định là trang
            }
            return !NON_HTML_EXTENSIONS.contains(lastSegment.substring(dot));
        } catch (URISyntaxException e) {
            return false;
        }
    }

    /** Host của URL đã chuẩn hoá (chữ thường), rỗng nếu không phân giải được. */
    public static Optional<String> hostOf(String url) {
        try {
            String host = new URI(url).getHost();
            return host == null ? Optional.empty() : Optional.of(host.toLowerCase(Locale.ROOT));
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
    }

    /**
     * Khớp include/exclude pattern của config (§4.2 v0.1). Pattern là chuỗi
     * con đơn giản (không phải regex) -- cố ý: người dùng gõ "/docs/" chứ
     * không gõ biểu thức chính quy, và regex do người dùng nhập là một
     * nguồn ReDoS không cần thiết.
     */
    public static boolean matchesPatterns(String url, List<String> includePatterns, List<String> excludePatterns) {
        if (excludePatterns != null && excludePatterns.stream().anyMatch(p -> !p.isBlank() && url.contains(p))) {
            return false;
        }
        if (includePatterns == null || includePatterns.isEmpty()) {
            return true;
        }
        return includePatterns.stream().anyMatch(p -> !p.isBlank() && url.contains(p));
    }

    /** Tiện ích cho test/gọi nhanh với mảng. */
    public static boolean matchesPatterns(String url, String[] include, String[] exclude) {
        return matchesPatterns(url,
                include == null ? List.of() : Arrays.asList(include),
                exclude == null ? List.of() : Arrays.asList(exclude));
    }
}
