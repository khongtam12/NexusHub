package iuh.fit.workspaceservice.security;

/**
 * Khớp tên hằng số với các giá trị AdminAuditAction mới thêm ở identity-service — tên enum được
 * gửi nguyên văn qua POST /internal/admin/audit-logs, phía identity-service parse lại bằng đúng
 * tên hằng số.
 */
public enum TenantAdminAction {
    SUSPEND_TENANT,
    ACTIVATE_TENANT,
    DELETE_TENANT,
    RESTORE_TENANT,
    UPDATE_TENANT_QUOTA
}
