package iuh.fit.identityservice.dto.request;

import jakarta.servlet.http.HttpServletRequest;

public record ClientInfo(String userAgent, String ipAddress) {

    private static final int MAX_LENGTH = 255;

    public static ClientInfo unknown() {
        return new ClientInfo(null, null);
    }

    public static ClientInfo from(HttpServletRequest request) {
        if (request == null) {
            return unknown();
        }
        return new ClientInfo(truncate(request.getHeader("User-Agent")), truncate(clientIp(request)));
    }

    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String first = forwarded.split(",")[0].trim();
            if (!first.isEmpty()) {
                return first;
            }
        }
        return request.getRemoteAddr();
    }

    private static String truncate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.length() > MAX_LENGTH ? value.substring(0, MAX_LENGTH) : value;
    }
}
