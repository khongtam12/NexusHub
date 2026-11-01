package iuh.fit.workspaceservice.service;

import feign.FeignException;
import iuh.fit.workspaceservice.client.MembershipClient;
import iuh.fit.workspaceservice.dto.internal.MemberRoleResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;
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
            return member != null ? member.role() : null;
        } catch (FeignException e) {
            log.warn("Could not resolve role of user {} in tenant {}: {}", userId, tenantId, e.getMessage());
            return null;
        }
    }
}
