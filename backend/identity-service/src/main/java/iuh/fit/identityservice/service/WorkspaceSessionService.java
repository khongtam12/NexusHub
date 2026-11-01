package iuh.fit.identityservice.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.FeignException;
import iuh.fit.identityservice.client.MembershipClient;
import iuh.fit.identityservice.dto.response.WorkspaceMemberResponse;
import iuh.fit.identityservice.exception.AppException;
import iuh.fit.identityservice.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class WorkspaceSessionService {

    private static final int MAX_MEMBERS = 100_000;
    private static final String OWNER = "OWNER";
    private static final String ADMIN = "ADMIN";
    private static final String ACTIVE = "ACTIVE";
    private static final String SETTINGS_MODULE = "settings";
    private static final String SECURITY_PERMISSION = "settings:general";
    private static final Set<String> FULL_ACCESS = Set.of("ALL", "FULL");

    private final MembershipClient membershipClient;
    private final UserSessionService userSessionService;
    private final ObjectMapper objectMapper;

    public int signOutTeammates(String tenantId, String callerId) {
        String callerRole = requireAllowedRole(tenantId, callerId);
        boolean callerIsOwner = OWNER.equals(callerRole);

        List<String> targets = membershipClient.getWorkspaceMembers(tenantId, MAX_MEMBERS).stream()
                .filter(member -> member.userId() != null && !member.userId().isBlank())
                .filter(member -> !member.userId().equals(callerId))
                .filter(member -> callerIsOwner || !OWNER.equals(member.role()))
                .map(WorkspaceMemberResponse::userId)
                .distinct()
                .toList();

        userSessionService.signOutUsers(targets);
        log.info("User {} ({}) signed out {} teammates of tenant {}", callerId, callerRole, targets.size(), tenantId);
        return targets.size();
    }

    private String requireAllowedRole(String tenantId, String callerId) {
        if (isBlank(tenantId) || isBlank(callerId)) {
            throw new AppException(ErrorCode.WORKSPACE_ACTION_FORBIDDEN);
        }
        try {
            Map<String, Object> member = membershipClient.getMemberDetail(tenantId, callerId);
            String role = member != null ? asText(member.get("role")) : null;
            String status = member != null ? asText(member.get("status")) : null;
            if (role == null || !ACTIVE.equals(status)) {
                throw new AppException(ErrorCode.WORKSPACE_ACTION_FORBIDDEN);
            }
            if (OWNER.equals(role) || ADMIN.equals(role)
                    || hasSecurityPermission(membershipClient.getMemberPermissionsJson(tenantId, callerId))) {
                return role;
            }
        } catch (FeignException e) {
            log.warn("Could not resolve permissions of user {} in tenant {}: {}", callerId, tenantId, e.getMessage());
        }
        throw new AppException(ErrorCode.WORKSPACE_ACTION_FORBIDDEN);
    }

    private boolean hasSecurityPermission(String permissionsJson) {
        if (isBlank(permissionsJson)) {
            return false;
        }
        try {
            JsonNode settings = objectMapper.readTree(permissionsJson).path(SETTINGS_MODULE);
            if (FULL_ACCESS.contains(settings.path("access").asText(""))) {
                return true;
            }
            for (JsonNode granted : settings.path("granted")) {
                if (SECURITY_PERMISSION.equals(granted.asText())) {
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            log.warn("Could not parse member permissions: {}", e.getMessage());
            return false;
        }
    }

    private String asText(Object value) {
        return value != null ? value.toString() : null;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
