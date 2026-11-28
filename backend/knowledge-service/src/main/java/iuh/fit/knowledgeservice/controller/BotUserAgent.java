package iuh.fit.knowledgeservice.controller;

import jakarta.servlet.http.HttpServletRequest;

import java.util.List;
import java.util.Locale;

final class BotUserAgent {
    private static final List<String> MARKERS = List.of(
            "bot", "crawler", "spider", "slurp", "headless", "preview", "lighthouse", "facebookexternalhit");

    private BotUserAgent() {
    }

    static boolean matches(HttpServletRequest request) {
        String userAgent = request.getHeader("User-Agent");
        if (userAgent == null || userAgent.isBlank()) {
            return true;
        }
        String normalized = userAgent.toLowerCase(Locale.ROOT);
        return MARKERS.stream().anyMatch(normalized::contains);
    }
}
