package iuh.fit.workspaceservice.service;

import feign.FeignException;
import iuh.fit.workspaceservice.client.MembershipClient;
import iuh.fit.workspaceservice.dto.internal.MemberRoleResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class WorkspaceAccessGuard {

    private static final Set<String> OWNER_ONLY = Set.of("OWNER");
    private static final Set<String> OWNER_OR_ADMIN = Set.of("OWNER", "ADMIN");

    private final MembershipClient membershipClient;

    public void requireOwner(String tenantId, String userId) {
        requireRole(tenantId, userId, OWNER_ONLY);
    }

    public void requireOwnerOrAdmin(String tenantId, String userId) {
        requireRole(tenantId, userId, OWNER_OR_ADMIN);
    }

    public void requireSettingsPermission(String tenantId, String userId, String permissionKey) {
        requirePermission(tenantId, userId, "settings", permissionKey);
    }

    public void requirePermission(String tenantId, String userId, String moduleKey, String permissionKey) {
        if (userId == null || userId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not have permission to do this");
        }
        MemberRoleResponse member;
        try {
            member = membershipClient.getMemberRole(tenantId, userId);
        } catch (FeignException e) {
            log.warn("Could not resolve member detail of user {} in tenant {}: {}", userId, tenantId, e.getMessage());
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not have permission to do this");
        }
        if (member == null || !hasPermission(member, moduleKey, permissionKey)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not have permission to do this");
        }
    }

    private boolean hasPermission(MemberRoleResponse member, String moduleKey, String permissionKey) {
        Map<String, Object> perms = member.effectivePermissions();
        if (perms == null || !(perms.get(moduleKey) instanceof Map<?, ?> moduleConfig)) {
            return false;
        }
        String access = moduleConfig.get("access") == null
                ? ""
                : String.valueOf(moduleConfig.get("access")).trim().toUpperCase(Locale.ROOT);
        if ("ALL".equals(access) || "FULL".equals(access)) {
            return true;
        }
        if ("SOME".equals(access) && moduleConfig.get("granted") instanceof Collection<?> granted) {
            return granted.stream().map(String::valueOf).anyMatch(permissionKey::equals);
        }
        return false;
    }

    private void requireRole(String tenantId, String userId, Set<String> allowedRoles) {
        String role = resolveRole(tenantId, userId);
        if (role == null || !allowedRoles.contains(role.trim().toUpperCase(Locale.ROOT))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not have permission to do this");
        }
    }

    private String resolveRole(String tenantId, String userId) {
        if (userId == null || userId.isBlank()) {
            return null;
        }
        try {
            MemberRoleResponse member = membershipClient.getMemberRole(tenantId, userId);
            return member != null && "ACTIVE".equals(member.status()) ? member.role() : null;
        } catch (FeignException e) {
            log.warn("Could not resolve role of user {} in tenant {}: {}", userId, tenantId, e.getMessage());
            return null;
        }
    }
}
