package iuh.fit.workspaceservice.security;

/** Người thực hiện một hành động admin trên tenant — luôn dẫn xuất từ actor thật của
 * identity-service (AdminActorClient), không bao giờ tin trực tiếp claim trong JWT. */
public record AdminActor(String userId, String email, AdminSystemRole systemRole) {

    public boolean isSuperAdmin() {
        return systemRole == AdminSystemRole.SUPER_ADMIN;
    }

    public boolean isAtLeastSupportAdmin() {
        return systemRole == AdminSystemRole.SUPER_ADMIN || systemRole == AdminSystemRole.SUPPORT_ADMIN;
    }
}
