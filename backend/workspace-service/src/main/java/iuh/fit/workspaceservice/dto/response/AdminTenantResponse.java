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
        String planCode,
        String planName,
        String subscriptionStatus,
        Integer maxAgents,
        Integer maxChannels,
        Integer maxKbSizeMb,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        LocalDateTime deletedAt) {

    public static AdminTenantResponse from(Tenant tenant) {
        return from(tenant, null, null, null, null, null, null);
    }

    public static AdminTenantResponse from(
            Tenant tenant,
            String planCode,
            String planName,
            String subscriptionStatus,
            Integer maxAgents,
            Integer maxChannels,
            Integer maxKbSizeMb) {
        return new AdminTenantResponse(
                tenant.getId(),
                tenant.getName(),
                tenant.getSlug(),
                tenant.getAppId(),
                tenant.getStatus(),
                tenant.getActiveMode(),
                planCode,
                planName,
                subscriptionStatus,
                maxAgents,
                maxChannels,
                maxKbSizeMb,
                tenant.getCreatedAt(),
                tenant.getUpdatedAt(),
                tenant.getDeletedAt());
    }
}
