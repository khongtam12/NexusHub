package iuh.fit.workspaceservice.dto.request;

import iuh.fit.workspaceservice.model.TenantStatus;

public record ChangeTenantStatusRequest(TenantStatus status, String reason) {
}
