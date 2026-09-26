package iuh.fit.workspaceservice.dto.internal;

import iuh.fit.workspaceservice.security.AdminSystemRole;

public record ActorResponse(String userId, String email, AdminSystemRole systemRole) {
}
