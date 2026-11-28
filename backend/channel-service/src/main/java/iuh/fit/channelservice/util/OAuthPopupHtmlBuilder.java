package iuh.fit.channelservice.util;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Renders the lightweight OAuth callback popup HTML shared by Facebook & Instagram OAuth flows
 * without pulling in a full template engine.
 */
@Component
public class OAuthPopupHtmlBuilder {

    private static final String TEMPLATE_PATH = "templates/oauth-popup.html";

    private final ObjectMapper objectMapper;
    private final String template;

    public OAuthPopupHtmlBuilder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.template = loadTemplate();
    }

    public String render(Map<String, Object> payload, String message, String targetOrigin) {
        String safeJson = toSafeScriptJson(payload);
        String safeOrigin = toSafeScriptJson(sanitizeOrigin(targetOrigin));
        String safeMessageHtml = escapeHtml(message);
        return template
                .replace("{{PAYLOAD_JSON}}", safeJson)
                .replace("{{TARGET_ORIGIN}}", safeOrigin)
                .replace("{{MESSAGE_HTML}}", safeMessageHtml);
    }

    private String toSafeScriptJson(Object value) {
        try {
            String json = objectMapper.writeValueAsString(value);
            // Prevent </script> breakout and JS line-separator issues inside inline <script>.
            return json
                    .replace("<", "\\u003c")
                    .replace(">", "\\u003e")
                    .replace("&", "\\u0026")
                    .replace("\u2028", "\\u2028")
                    .replace("\u2029", "\\u2029");
        } catch (Exception ex) {
            return "{}";
        }
    }

    private static String sanitizeOrigin(String origin) {
        if (origin == null || origin.isBlank()) {
            return "*";
        }
        try {
            URI uri = URI.create(origin.trim());
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if ((!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) || host == null || host.isBlank()) {
                return "*";
            }
            int port = uri.getPort();
            return port > 0 ? scheme + "://" + host + ":" + port : scheme + "://" + host;
        } catch (IllegalArgumentException ex) {
            return "*";
        }
    }

    private static String escapeHtml(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private static String loadTemplate() {
        ClassPathResource resource = new ClassPathResource(TEMPLATE_PATH);
        try (InputStream is = resource.getInputStream()) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to load OAuth popup template: " + TEMPLATE_PATH, ex);
        }
    }
}

