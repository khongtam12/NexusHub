package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.dto.response.ChannelResponse;
import iuh.fit.channelservice.service.ChannelService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class FacebookOAuthController {

    private final ChannelService channelService;

    @GetMapping(value = "/api/v1/public/facebook/oauth/callback", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> completeFacebookOAuth(
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String error,
            @RequestParam(name = "error_description", required = false) String errorDescription) {
        try {
            if (error != null && !error.isBlank()) {
                return ResponseEntity.ok(facebookOAuthPopupHtml(false, null,
                        firstNonBlank(errorDescription, error)));
            }
            ChannelResponse channel = channelService.completeFacebookOAuth(code, state);
            return ResponseEntity.ok(facebookOAuthPopupHtml(true, channel.getId(), "Facebook Page connected."));
        } catch (Exception ex) {
            return ResponseEntity.ok(facebookOAuthPopupHtml(false, null, ex.getMessage()));
        }
    }

    private String facebookOAuthPopupHtml(boolean ok, String channelId, String message) {
        return """
                <!doctype html>
                <html><body>
                <script>
                window.opener && window.opener.postMessage({
                  type: 'nexushub.facebook.oauth',
                  ok: %s,
                  channelId: '%s',
                  message: '%s'
                }, '*');
                window.close();
                </script>
                <p>%s</p>
                </body></html>
                """.formatted(ok, escapeJs(channelId), escapeJs(message), escapeHtml(message));
    }

    private String firstNonBlank(String first, String fallback) {
        return first != null && !first.isBlank() ? first : fallback;
    }

    private String escapeJs(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("\r", "")
                .replace("\n", "\\n");
    }

    private String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
