package iuh.fit.knowledgeservice.service.crawl;

import lombok.extern.slf4j.Slf4j;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Slf4j
public final class RobotsTxt {

    private final List<String> disallow = new ArrayList<>();
    private final List<String> allow = new ArrayList<>();
    private final List<String> sitemaps = new ArrayList<>();

    private RobotsTxt() {
    }

    public static RobotsTxt permissive() {
        return new RobotsTxt();
    }

    public static RobotsTxt parse(byte[] content) {
        RobotsTxt robots = new RobotsTxt();
        if (content == null || content.length == 0) {
            return robots;
        }
        boolean groupAppliesToUs = false;
        boolean sawAnyUserAgent = false;

        for (String rawLine : new String(content, StandardCharsets.UTF_8).split("\\r?\\n")) {
            String line = rawLine;
            int hash = line.indexOf('#');
            if (hash >= 0) {
                line = line.substring(0, hash);
            }
            line = line.trim();
            if (line.isEmpty()) {
                continue;
            }
            int colon = line.indexOf(':');
            if (colon < 0) {
                continue;
            }
            String field = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = line.substring(colon + 1).trim();

            switch (field) {
                case "user-agent" -> {
                    String ua = value.toLowerCase(Locale.ROOT);
                    boolean matchesUs = "*".equals(ua) || USER_AGENT_TOKEN.contains(ua) || ua.contains(USER_AGENT_TOKEN);
                    if (!sawAnyUserAgent || !groupAppliesToUs) {
                        groupAppliesToUs = matchesUs;
                    } else {
                        groupAppliesToUs = groupAppliesToUs || matchesUs;
                    }
                    sawAnyUserAgent = true;
                }
                case "disallow" -> {
                    if (groupAppliesToUs && !value.isEmpty()) {
                        robots.disallow.add(value);
                    }
                }
                case "allow" -> {
                    if (groupAppliesToUs && !value.isEmpty()) {
                        robots.allow.add(value);
                    }
                }
                case "sitemap" -> robots.sitemaps.add(value);
                default -> {
                }
            }
        }
        return robots;
    }

    private static final String USER_AGENT_TOKEN = "nexushubbot";

    public List<String> getSitemaps() {
        return List.copyOf(sitemaps);
    }

    public boolean isAllowed(String url) {
        String path;
        try {
            URI uri = new URI(url);
            path = uri.getPath() == null ? "/" : uri.getPath();
            if (uri.getQuery() != null) {
                path = path + "?" + uri.getQuery();
            }
        } catch (Exception e) {
            return true;
        }
        int longestDisallow = longestMatch(disallow, path);
        int longestAllow = longestMatch(allow, path);
        if (longestDisallow < 0) {
            return true;
        }
        return longestAllow >= longestDisallow;
    }

    private int longestMatch(List<String> rules, String path) {
        int best = -1;
        for (String rule : rules) {
            if (matches(rule, path) && rule.length() > best) {
                best = rule.length();
            }
        }
        return best;
    }

    private boolean matches(String rule, String path) {
        if (!rule.contains("*")) {
            return path.startsWith(rule);
        }
        String[] parts = rule.split("\\*", -1);
        int index = 0;
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].isEmpty()) {
                continue;
            }
            int found = path.indexOf(parts[i], index);
            if (i == 0 && found != 0) {
                return false;
            }
            if (found < 0) {
                return false;
            }
            index = found + parts[i].length();
        }
        return true;
    }
}
