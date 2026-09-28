package iuh.fit.identityservice.security;

import iuh.fit.identityservice.model.enums.SystemRole;

/**
 * Người thực hiện một hành động admin. Luôn được dẫn xuất từ JWT đã xác thực,
 * không bao giờ từ header X-User-Id (gateway không set được header đó vì
 * userHeaderFilter chạy trước khi authentication xảy ra).
 */
public record AdminActor(String userId, String email, SystemRole systemRole) {

    public static final AdminActor SYSTEM = new AdminActor(null, "system", null);

    public boolean isSuperAdmin() {
        return systemRole == SystemRole.SUPER_ADMIN;
    }
}
