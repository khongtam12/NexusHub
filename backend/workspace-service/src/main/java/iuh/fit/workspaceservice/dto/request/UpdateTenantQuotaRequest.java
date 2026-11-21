package iuh.fit.workspaceservice.dto.request;

import iuh.fit.workspaceservice.model.TenantMode;

public record UpdateTenantQuotaRequest(
        TenantMode activeMode,
        String reason
) {
}
