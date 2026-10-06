package iuh.fit.workspaceservice.security;

public record AdminActor(String userId, String email, AdminSystemRole systemRole) {

    public boolean isSuperAdmin() {
        return systemRole == AdminSystemRole.SUPER_ADMIN;
    }

    public boolean isAtLeastSupportAdmin() {
        return systemRole == AdminSystemRole.SUPER_ADMIN || systemRole == AdminSystemRole.SUPPORT_ADMIN;
    }
}
