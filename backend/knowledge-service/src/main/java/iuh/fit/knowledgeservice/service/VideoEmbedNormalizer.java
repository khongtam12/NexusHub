package iuh.fit.knowledgeservice.service;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.regex.Pattern;

public final class VideoEmbedNormalizer {
    private VideoEmbedNormalizer() {
    }

    private static final Pattern YOUTUBE_ID = Pattern.compile("^[A-Za-z0-9_-]{6,}$");
    private static final Pattern VIMEO_ID = Pattern.compile("^[0-9]+$");
    private static final Pattern WISTIA_ID = Pattern.compile("^[A-Za-z0-9]{4,}$");

    public static String normalize(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return null;
        }
        URI uri;
        try {
            uri = new URI(rawUrl.trim());
        } catch (URISyntaxException e) {
            return null;
        }
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            return null;
        }
        String host = uri.getHost();
        if (host == null) {
            return null;
        }
        host = host.toLowerCase(Locale.ROOT);
        String path = uri.getPath() == null ? "" : uri.getPath();

        if (isYoutubeHost(host)) {
            String id = extractYoutubeId(host, path, uri.getQuery());
            return id != null ? "youtube:" + id : null;
        }
        if (isVimeoHost(host)) {
            String id = extractVimeoId(host, path);
            return id != null ? "vimeo:" + id : null;
        }
        if (isWistiaHost(host)) {
            String id = extractWistiaId(path);
            return id != null ? "wistia:" + id : null;
        }
        return null;
    }

    private static boolean isYoutubeHost(String host) {
        return host.equals("youtube.com") || host.equals("www.youtube.com") || host.equals("m.youtube.com")
                || host.equals("youtu.be") || host.equals("youtube-nocookie.com")
                || host.equals("www.youtube-nocookie.com");
    }

    private static boolean isVimeoHost(String host) {
        return host.equals("vimeo.com") || host.equals("www.vimeo.com") || host.equals("player.vimeo.com");
    }

    private static boolean isWistiaHost(String host) {
        return host.equals("fast.wistia.net") || host.equals("fast.wistia.com");
    }

    private static String extractYoutubeId(String host, String path, String query) {
        if (host.equals("youtu.be")) {
            return validYoutubeId(firstSegment(path));
        }
        if (path.startsWith("/embed/")) {
            return validYoutubeId(firstSegment(path.substring("/embed/".length())));
        }
        if (path.equals("/watch") && query != null) {
            for (String param : query.split("&")) {
                int eq = param.indexOf('=');
                if (eq > 0 && "v".equals(param.substring(0, eq))) {
                    return validYoutubeId(param.substring(eq + 1));
                }
            }
        }
        return null;
    }

    private static String extractVimeoId(String host, String path) {
        if (host.equals("player.vimeo.com")) {
            return path.startsWith("/video/") ? validVimeoId(firstSegment(path.substring("/video/".length()))) : null;
        }
        return validVimeoId(firstSegment(path));
    }

    private static String extractWistiaId(String path) {
        return path.startsWith("/embed/iframe/") ? validWistiaId(firstSegment(path.substring("/embed/iframe/".length()))) : null;
    }

    private static String firstSegment(String path) {
        String trimmed = path.startsWith("/") ? path.substring(1) : path;
        int slash = trimmed.indexOf('/');
        return slash >= 0 ? trimmed.substring(0, slash) : trimmed;
    }

    private static String validYoutubeId(String candidate) {
        return candidate != null && YOUTUBE_ID.matcher(candidate).matches() ? candidate : null;
    }

    private static String validVimeoId(String candidate) {
        return candidate != null && VIMEO_ID.matcher(candidate).matches() ? candidate : null;
    }

    private static String validWistiaId(String candidate) {
        return candidate != null && WISTIA_ID.matcher(candidate).matches() ? candidate : null;
    }
}
