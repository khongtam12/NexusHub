package iuh.fit.workspaceservice.dto.request;

import iuh.fit.workspaceservice.model.TenantMode;

public record UpdateTenantQuotaRequest(
        Integer maxAgents,
        Integer maxChannels,
        Integer maxKbSizeMb,
        TenantMode activeMode,
        String reason
) {
}
