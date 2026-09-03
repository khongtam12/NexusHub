package iuh.fit.knowledgeservice.service.crawl;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

public final class UrlNormalizer {
    private UrlNormalizer() {
    }

    private static final Set<String> TRACKING_PARAM_PREFIXES = Set.of("utm_");
    private static final Set<String> TRACKING_PARAMS = Set.of("fbclid", "gclid", "msclkid", "mc_eid", "igshid");

    private static final Set<String> NON_HTML_EXTENSIONS = Set.of(
            ".jpg", ".jpeg", ".png", ".gif", ".webp", ".svg", ".ico", ".bmp", ".tiff",
            ".css", ".js", ".mjs", ".json", ".xml", ".rss", ".atom",
            ".zip", ".tar", ".gz", ".rar", ".7z",
            ".mp4", ".webm", ".avi", ".mov", ".mp3", ".wav", ".ogg", ".flac",
            ".pdf", ".doc", ".docx", ".xls", ".xlsx", ".ppt", ".pptx",
            ".woff", ".woff2", ".ttf", ".eot", ".otf",
            ".exe", ".dmg", ".apk", ".iso");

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
        if (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }

        String query = stripTrackingParams(uri.getQuery());

        StringBuilder sb = new StringBuilder();
        sb.append(scheme.toLowerCase(Locale.ROOT)).append("://").append(host.toLowerCase(Locale.ROOT));
        int port = uri.getPort();
        if (port != -1 && !isDefaultPort(scheme, port)) {
            sb.append(':').append(port);
        }
        sb.append(path);
        if (query != null && !query.isBlank()) {
            sb.append('?').append(query);
        }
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
        return kept.isEmpty() ? null : String.join("&", kept);
    }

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
                return true;
            }
            return !NON_HTML_EXTENSIONS.contains(lastSegment.substring(dot));
        } catch (URISyntaxException e) {
            return false;
        }
    }

    public static Optional<String> hostOf(String url) {
        try {
            String host = new URI(url).getHost();
            return host == null ? Optional.empty() : Optional.of(host.toLowerCase(Locale.ROOT));
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
    }

    public static boolean matchesPatterns(String url, List<String> includePatterns, List<String> excludePatterns) {
        if (excludePatterns != null && excludePatterns.stream().anyMatch(p -> !p.isBlank() && url.contains(p))) {
            return false;
        }
        if (includePatterns == null || includePatterns.isEmpty()) {
            return true;
        }
        return includePatterns.stream().anyMatch(p -> !p.isBlank() && url.contains(p));
    }

    public static boolean matchesPatterns(String url, String[] include, String[] exclude) {
        return matchesPatterns(url,
                include == null ? List.of() : Arrays.asList(include),
                exclude == null ? List.of() : Arrays.asList(exclude));
    }
}
