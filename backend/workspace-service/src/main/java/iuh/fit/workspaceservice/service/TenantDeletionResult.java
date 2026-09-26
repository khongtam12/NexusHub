package iuh.fit.workspaceservice.service;

import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.TenantStatus;

/** Kết quả của TenantService.scheduleForDeletion — previousStatus cần cho việc ghi audit ở
 * phía admin (AdminTenantService), TenantService không biết/không cần biết về audit. */
public record TenantDeletionResult(TenantStatus previousStatus, Tenant tenant) {
}
