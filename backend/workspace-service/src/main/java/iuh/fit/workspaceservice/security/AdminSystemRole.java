package iuh.fit.workspaceservice.security;

/**
 * Khớp tên hằng số với SystemRole bên identity-service (nguồn sự thật duy nhất) — Jackson map
 * theo tên khi giải mã response của AdminActorClient. Ba giá trị này rất ổn định (nền tảng phân
 * quyền admin), khác AdminAuditAction vốn có thể thêm giá trị mới theo tính năng.
 */
public enum AdminSystemRole {
    USER,
    SUPPORT_ADMIN,
    SUPER_ADMIN
}
