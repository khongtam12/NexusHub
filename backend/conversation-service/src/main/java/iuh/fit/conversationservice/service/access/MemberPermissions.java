package iuh.fit.conversationservice.service.access;

import com.fasterxml.jackson.databind.JsonNode;

public record MemberPermissions(String memberId, String role, JsonNode permissions) {

    public boolean allows(String module, String key) {
        if ("OWNER".equals(role)) {
            return true;
        }

        JsonNode modulePermission = permissions.get(module);
        if (modulePermission == null || modulePermission.isNull()) {
            return "ADMIN".equals(role);
        }

        String access = modulePermission.path("access").asText("").toUpperCase();
        if ("ALL".equals(access) || "FULL".equals(access)) {
            return true;
        }
        if ("SOME".equals(access)) {
            for (JsonNode granted : modulePermission.path("granted")) {
                if (key.equals(granted.asText())) {
                    return true;
                }
            }
        }
        return false;
    }
}
