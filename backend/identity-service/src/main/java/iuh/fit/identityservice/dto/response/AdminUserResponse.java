package iuh.fit.identityservice.dto.response;

import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.model.enums.UserStatus;

import java.time.LocalDateTime;

public record AdminUserResponse(
        String id,
        String email,
        String firstName,
        String lastName,
        String avatarUrl,
        SystemRole systemRole,
        UserStatus status,
        String lastActiveTenantId,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {

    public static AdminUserResponse from(User user) {
        return new AdminUserResponse(
                user.getId(),
                user.getEmail(),
                user.getFirstName(),
                user.getLastName(),
                user.getAvatarUrl(),
                user.getSystemRole(),
                user.getStatus(),
                user.getLastActiveTenantId(),
                user.getCreatedAt(),
                user.getUpdatedAt());
    }
}
