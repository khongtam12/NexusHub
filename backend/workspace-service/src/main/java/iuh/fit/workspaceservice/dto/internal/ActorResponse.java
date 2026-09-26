package iuh.fit.workspaceservice.dto.internal;

import iuh.fit.workspaceservice.security.AdminSystemRole;

/** Khớp InternalActorResponse bên identity-service (GET /internal/admin/actors/{userId}). */
public record ActorResponse(String userId, String email, AdminSystemRole systemRole) {
}
