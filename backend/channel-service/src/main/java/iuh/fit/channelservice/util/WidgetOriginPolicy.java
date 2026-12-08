package iuh.fit.channelservice.util;

import java.net.URI;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;

public final class WidgetOriginPolicy {

    public static final String CONFIG_DOMAIN = "domain";

    private WidgetOriginPolicy() {
    }

    public static boolean hasDomains(Map<String, Object> config) {
        return config != null && config.get(CONFIG_DOMAIN) instanceof String domains
                && Arrays.stream(domains.split(",", -1)).allMatch(value -> !configuredOrigin(value).isEmpty());
    }

    public static boolean isAllowed(Map<String, Object> config, String origin) {
        String normalized = normalizeOrigin(origin);
        return !normalized.isEmpty() && hasDomains(config)
                && Arrays.stream(((String) config.get(CONFIG_DOMAIN)).split(","))
                        .map(WidgetOriginPolicy::configuredOrigin).anyMatch(normalized::equals);
    }

    private static String configuredOrigin(String value) {
        String entry = value.trim().toLowerCase(Locale.ROOT);
        if (entry.endsWith("/")) entry = entry.substring(0, entry.length() - 1);
        if (!entry.contains("://")) {
            boolean local = entry.matches("(localhost|127\\.0\\.0\\.1|\\[::1\\])(:[0-9]+)?");
            entry = (local ? "http://" : "https://") + entry;
        }
        return normalizeOrigin(entry);
    }

    public static String normalizeOrigin(String value) {
        if (value == null || value.isBlank()) return "";
        try {
            URI uri = URI.create(value);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            int port = uri.getPort();
            if (scheme == null || host == null || uri.getRawUserInfo() != null
                    || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || !"".equals(uri.getRawPath()) || port == 0 || port > 65535
                    || uri.getRawAuthority().endsWith(":")) return "";
            scheme = scheme.toLowerCase(Locale.ROOT);
            if (!scheme.equals("https") && !scheme.equals("http")) return "";
            boolean defaultPort = port == -1 || (scheme.equals("https") ? port == 443 : port == 80);
            return scheme + "://" + host.toLowerCase(Locale.ROOT) + (defaultPort ? "" : ":" + port);
        } catch (IllegalArgumentException e) {
            return "";
        }
    }
}
