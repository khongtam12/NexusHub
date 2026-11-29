package iuh.fit.workspaceservice.dto.internal;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.Map;

@JsonIgnoreProperties(ignoreUnknown = true)
public record MemberRoleResponse(
        String role,
        String status,
        Map<String, Object> effectivePermissions) {

    public MemberRoleResponse(String role) {
        this(role, null, null);
    }

    public MemberRoleResponse(String role, Map<String, Object> effectivePermissions) {
        this(role, null, effectivePermissions);
    }
}
