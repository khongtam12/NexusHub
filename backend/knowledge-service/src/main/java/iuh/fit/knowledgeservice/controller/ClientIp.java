package iuh.fit.knowledgeservice.controller;

import jakarta.servlet.http.HttpServletRequest;

import java.util.Arrays;
import java.util.List;

final class ClientIp {
    private ClientIp() {
    }

    static String of(HttpServletRequest request, int trustedProxyHops) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null) {
            List<String> parts = Arrays.stream(forwarded.split(","))
                    .map(String::trim)
                    .filter(part -> !part.isEmpty())
                    .toList();
            if (!parts.isEmpty()) {
                int hops = Math.max(1, trustedProxyHops);
                return parts.size() >= hops ? parts.get(parts.size() - hops) : parts.get(0);
            }
        }
        return request.getRemoteAddr();
    }
}
