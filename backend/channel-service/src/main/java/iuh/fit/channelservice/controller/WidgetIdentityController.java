package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.service.WidgetOrderIdentity;
import iuh.fit.channelservice.service.WidgetPublicService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/public/widget/identity/{channelId}")
@RequiredArgsConstructor
public class WidgetIdentityController {
    private final WidgetPublicService widgets;
    private final WidgetOrderIdentity identities;
    public record Exchange(String guestId, String assertion) {}
    public record Logout(String guestId, UUID session) {}

    @PostMapping
    public ResponseEntity<?> exchange(@PathVariable String channelId, @RequestBody Exchange body,
            @RequestHeader("X-Widget-Visitor-Token") String visitor, @RequestHeader("Origin") String origin) {
        String tenant = widgets.activeIdentityTenant(channelId, origin);
        String session = identities.exchange(tenant, channelId, body.guestId(), visitor, body.assertion());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("session", session));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@PathVariable String channelId, @RequestBody Logout body,
            @RequestHeader("X-Widget-Visitor-Token") String visitor, @RequestHeader("Origin") String origin) {
        String tenant = widgets.activeIdentityTenant(channelId, origin);
        if (body.session() == null) return ResponseEntity.badRequest().build();
        identities.revoke(tenant, channelId, body.guestId(), visitor, body.session());
        return ResponseEntity.noContent().build();
    }
}
