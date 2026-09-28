package iuh.fit.workspaceservice.service;

import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.TenantStatus;

public record TenantDeletionResult(TenantStatus previousStatus, Tenant tenant) {
}
