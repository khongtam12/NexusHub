package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.dto.response.FacebookOAuthPageSelectionResponse;
import iuh.fit.channelservice.service.ChannelService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@Slf4j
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
            FacebookOAuthPageSelectionResponse selection = channelService.completeFacebookOAuth(code, state);
            return ResponseEntity.ok(facebookOAuthPopupHtml(true, selection.getSelectionToken(), "Choose a Facebook Page.", selection));
        } catch (Exception ex) {
            String traceId = UUID.randomUUID().toString();
            log.error("Facebook OAuth callback failed traceId={}", traceId, ex);
            return ResponseEntity.ok(facebookOAuthPopupHtml(false, null,
                    "Facebook could not be connected. Please try again. Reference: " + traceId));
        }
    }

    private String facebookOAuthPopupHtml(boolean ok, String token, String message) { return facebookOAuthPopupHtml(ok, token, message, null); }
    private String facebookOAuthPopupHtml(boolean ok, String token, String message, FacebookOAuthPageSelectionResponse selection) {
        return """
                <!doctype html>
                <html><body>
                <script>
                window.opener && window.opener.postMessage({
                  type: 'nexushub.facebook.oauth',
                  ok: %s,
                  selectionToken: '%s', pages: %s,
                  message: '%s'
                }, '*');
                window.close();
                </script>
                <p>%s</p>
                </body></html>
                """.formatted(ok, escapeJs(token), selection == null ? "[]" : pagesJson(selection), escapeJs(message), escapeHtml(message));
    }
    private String pagesJson(FacebookOAuthPageSelectionResponse selection) {
        return selection.getPages().stream().map(p -> "{id:'" + escapeJs(p.getId())
                + "',name:'" + escapeJs(p.getName()) + "',connectionStatus:'"
                + escapeJs(p.getConnectionStatus()) + "',reason:'" + escapeJs(p.getReason()) + "'}")
                .collect(java.util.stream.Collectors.joining(",", "[", "]"));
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
