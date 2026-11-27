package iuh.fit.conversationservice.service.access;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.conversationservice.client.MembershipClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
public class MemberPermissionResolver {

    private final MembershipClient membershipClient;
    private final ObjectMapper objectMapper;

    public Optional<MemberPermissions> resolve(String tenantId, String userId) {
        return resolve(tenantId, userId, false);
    }

    public Optional<MemberPermissions> resolveActive(String tenantId, String userId) {
        return resolve(tenantId, userId, true);
    }

    private Optional<MemberPermissions> resolve(String tenantId, String userId, boolean requireActive) {
        if (isBlank(tenantId) || isBlank(userId)) {
            return Optional.empty();
        }

        Map<String, Object> member;
        String permissionsJson;
        try {
            member = membershipClient.getMemberDetail(tenantId, userId);
            if (requireActive && (member == null || !"ACTIVE".equals(member.get("status"))
                    || !tenantId.equals(member.get("tenantId")) || !userId.equals(member.get("userId")))) {
                return Optional.empty();
            }
            permissionsJson = membershipClient.getMemberPermissionsJson(tenantId, userId);
        } catch (Exception e) {
            log.error("Failed to resolve member permissions for tenantId={}, userId={}", tenantId, userId, e);
            return Optional.empty();
        }

        Object memberId = member != null ? member.get("id") : null;
        if (!(memberId instanceof String id) || id.isBlank()) {
            return Optional.empty();
        }

        String role = member.get("role") instanceof String r ? r.toUpperCase() : "";
        return Optional.of(new MemberPermissions(id, role, parse(permissionsJson)));
    }

    private JsonNode parse(String permissionsJson) {
        if (isBlank(permissionsJson)) {
            return objectMapper.createObjectNode();
        }
        try {
            JsonNode node = objectMapper.readTree(permissionsJson);
            return node != null && node.isObject() ? node : objectMapper.createObjectNode();
        } catch (Exception e) {
            log.warn("Could not parse member permissions JSON: {}", e.getMessage());
            return objectMapper.createObjectNode();
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
