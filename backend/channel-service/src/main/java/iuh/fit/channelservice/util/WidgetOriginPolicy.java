package iuh.fit.channelservice.util;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public final class WidgetOriginPolicy {

    public static final String CONFIG_ENFORCE_DOMAIN = "enforceDomain";
    public static final String CONFIG_DOMAIN = "domain";

    private WidgetOriginPolicy() {
    }

    public static boolean isEnforced(Map<String, Object> config) {
        return config != null && Boolean.parseBoolean(String.valueOf(config.get(CONFIG_ENFORCE_DOMAIN)));
    }

    public static boolean hasDomains(Map<String, Object> config) {
        return !allowedHosts(config).isEmpty();
    }

    public static boolean isAllowed(Map<String, Object> config, String origin) {
        if (!isEnforced(config)) {
            return true;
        }
        String host = normalizeHost(origin);
        return !host.isEmpty() && allowedHosts(config).contains(host);
    }

    private static Set<String> allowedHosts(Map<String, Object> config) {
        Object domains = config != null ? config.get(CONFIG_DOMAIN) : null;
        if (domains == null) {
            return Set.of();
        }
        return Arrays.stream(String.valueOf(domains).split(","))
                .map(WidgetOriginPolicy::normalizeHost)
                .filter(host -> !host.isEmpty())
                .collect(Collectors.toSet());
    }

    private static String normalizeHost(String value) {
        if (value == null) {
            return "";
        }
        return value.trim()
                .toLowerCase(Locale.ROOT)
                .replaceFirst("^[a-z][a-z0-9+.-]*://", "")
                .replaceFirst("[/?#].*$", "")
                .replaceFirst(":\\d+$", "")
                .replaceFirst("^www\\.", "");
    }
}
