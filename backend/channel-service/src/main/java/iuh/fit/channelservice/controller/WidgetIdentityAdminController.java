package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.service.WidgetOrderIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/**
 * Self-service Owner/Admin management of per-channel Web Widget customer-verification
 * HS256 signing keys.
 */
@RestController
@RequestMapping("/api/v1/channels")
@RequiredArgsConstructor
public class WidgetIdentityAdminController {

    private static final String TENANT_HEADER = "X-Tenant-Id";

    private final WidgetOrderIdentity widgetOrderIdentity;

    private static void requireWorkspaceAdmin(String role) {
        String normalized = role == null ? "" : role.trim().toUpperCase();
        if (!"OWNER".equals(normalized) && !"ADMIN".equals(normalized)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Owner or Admin role is required");
        }
    }

    @GetMapping("/{id}/widget-identity")
    public ResponseEntity<WidgetOrderIdentity.IdentityKeyStatus> getWidgetIdentityKey(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable String id) {
        requireWorkspaceAdmin(role);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(widgetOrderIdentity.getIdentityKeyStatus(tenantId, id));
    }

    @PostMapping("/{id}/widget-identity/rotate")
    public ResponseEntity<WidgetOrderIdentity.IdentityKeyStatus> rotateWidgetIdentityKey(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable String id) {
        requireWorkspaceAdmin(role);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(widgetOrderIdentity.rotateIdentityKey(tenantId, id));
    }

    @DeleteMapping("/{id}/widget-identity")
    public ResponseEntity<Void> revokeWidgetIdentityKey(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable String id) {
        requireWorkspaceAdmin(role);
        widgetOrderIdentity.revokeIdentityKey(tenantId, id);
        return ResponseEntity.noContent().build();
    }
}
