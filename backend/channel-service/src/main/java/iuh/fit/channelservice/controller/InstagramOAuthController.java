package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.dto.response.ChannelResponse;
import iuh.fit.channelservice.service.ChannelService;
import iuh.fit.channelservice.util.OAuthPopupHtmlBuilder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@Slf4j
public class InstagramOAuthController {

    private final ChannelService channelService;
    private final OAuthPopupHtmlBuilder popupHtmlBuilder;

    @GetMapping(value = "/api/v1/public/instagram/oauth/callback", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> completeInstagramOAuth(
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String error,
            @RequestParam(name = "error_description", required = false) String errorDescription,
            @RequestParam(name = "error_reason", required = false) String errorReason) {
        try {
            if (error != null && !error.isBlank()) {
                return ResponseEntity.ok(renderPopup(false, null, null,
                        firstNonBlank(errorDescription, firstNonBlank(errorReason, error))));
            }
            ChannelResponse channel = channelService.completeInstagramOAuth(code, state);
            String username = channel.getConfig() != null && channel.getConfig().get("username") != null
                    ? String.valueOf(channel.getConfig().get("username"))
                    : channel.getDisplayName();
            return ResponseEntity.ok(renderPopup(true, channel.getId(), username, "Instagram account connected."));
        } catch (Exception ex) {
            String traceId = UUID.randomUUID().toString();
            log.error("Instagram OAuth callback failed traceId={}", traceId, ex);
            return ResponseEntity.ok(renderPopup(false, null, null,
                    firstNonBlank(ex.getMessage(), "Instagram could not be connected. Reference: " + traceId)));
        }
    }

    private String renderPopup(boolean ok, String channelId, String username, String message) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "nexushub.instagram.oauth");
        payload.put("ok", ok);
        payload.put("channelId", channelId != null ? channelId : "");
        payload.put("username", username != null ? username : "");
        payload.put("message", message != null ? message : "");
        return popupHtmlBuilder.render(payload, message, null);
    }

    private static String firstNonBlank(String a, String b) {
        return (a != null && !a.isBlank()) ? a : b;
    }
}
