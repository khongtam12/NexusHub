package iuh.fit.identityservice.dto.response;

import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.model.enums.UserStatus;

public record AdminUserResponse(
        String id,
        String email,
        String firstName,
        String lastName,
        String avatarUrl,
        SystemRole systemRole,
        UserStatus status,
        String lastActiveTenantId) {

    public static AdminUserResponse from(User user) {
        return new AdminUserResponse(
                user.getId(),
                user.getEmail(),
                user.getFirstName(),
                user.getLastName(),
                user.getAvatarUrl(),
                user.getSystemRole(),
                user.getStatus(),
                user.getLastActiveTenantId());
    }
}
