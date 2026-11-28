package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.dto.response.FacebookOAuthPageSelectionResponse;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@Slf4j
public class FacebookOAuthController {

    private final ChannelService channelService;
    private final OAuthPopupHtmlBuilder popupHtmlBuilder;

    @GetMapping(value = "/api/v1/public/facebook/oauth/callback", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> completeFacebookOAuth(
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String error,
            @RequestParam(name = "error_description", required = false) String errorDescription) {
        try {
            if (error != null && !error.isBlank()) {
                return ResponseEntity.ok(renderPopup(false, null,
                        firstNonBlank(errorDescription, error), null));
            }
            FacebookOAuthPageSelectionResponse selection = channelService.completeFacebookOAuth(code, state);
            return ResponseEntity.ok(renderPopup(true, selection.getSelectionToken(), "Choose a Facebook Page.", selection));
        } catch (Exception ex) {
            String traceId = UUID.randomUUID().toString();
            log.error("Facebook OAuth callback failed traceId={}", traceId, ex);
            return ResponseEntity.ok(renderPopup(false, null,
                    "Facebook could not be connected. Please try again. Reference: " + traceId, null));
        }
    }

    private String renderPopup(boolean ok, String token, String message, FacebookOAuthPageSelectionResponse selection) {
        List<Map<String, Object>> pages = selection == null || selection.getPages() == null
                ? List.of()
                : selection.getPages().stream().map(p -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("id", p.getId() != null ? p.getId() : "");
                    item.put("name", p.getName() != null ? p.getName() : "");
                    item.put("connectionStatus", p.getConnectionStatus() != null ? p.getConnectionStatus() : "");
                    item.put("reason", p.getReason() != null ? p.getReason() : "");
                    return item;
                }).toList();

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "nexushub.facebook.oauth");
        payload.put("ok", ok);
        payload.put("selectionToken", token != null ? token : "");
        payload.put("pages", pages);
        payload.put("message", message != null ? message : "");
        return popupHtmlBuilder.render(payload, message, null);
    }

    private static String firstNonBlank(String first, String fallback) {
        return first != null && !first.isBlank() ? first : fallback;
    }
}
