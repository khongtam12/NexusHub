package iuh.fit.workspaceservice.dto.response;

import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.TenantMode;
import iuh.fit.workspaceservice.model.TenantStatus;

import java.time.LocalDateTime;

public record AdminTenantResponse(
        String id,
        String name,
        String slug,
        String appId,
        TenantStatus status,
        TenantMode activeMode,
        Integer maxAgents,
        Integer maxChannels,
        Integer maxKbSizeMb,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        /** Mốc hết hạn khôi phục khi status=DELETING (null ở mọi trạng thái khác). */
        LocalDateTime deletedAt) {

    public static AdminTenantResponse from(Tenant tenant) {
        return new AdminTenantResponse(
                tenant.getId(),
                tenant.getName(),
                tenant.getSlug(),
                tenant.getAppId(),
                tenant.getStatus(),
                tenant.getActiveMode(),
                tenant.getMaxAgents(),
                tenant.getMaxChannels(),
                tenant.getMaxKbSizeMb(),
                tenant.getCreatedAt(),
                tenant.getUpdatedAt(),
                tenant.getDeletedAt());
    }
}
