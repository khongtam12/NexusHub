package iuh.fit.workspaceservice.dto.response;

import iuh.fit.workspaceservice.model.billing.BillingCycle;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record AdminPlanResponse(
        String id,
        String code,
        String name,
        String description,
        Integer tierRank,
        boolean active,
        String versionId,
        Integer versionNumber,
        LocalDateTime effectiveFrom,
        long activeTenantCount,
        List<PriceItem> prices,
        List<QuotaItem> quotas,
        List<FeatureItem> features
) {
    public record PriceItem(
            String id,
            BillingCycle billingCycle,
            String currency,
            Long amountMinor,
            BigDecimal discountPercent,
            BigDecimal taxPercent,
            Long discountMinor,
            Long taxMinor,
            Long totalMinor,
            boolean active
    ) {}

    public record QuotaItem(
            String quotaKey,
            String displayName,
            String unit,
            String owningService,
            Long limitValue,
            boolean unlimited
    ) {}

    public record FeatureItem(
            String featureKey,
            String displayName,
            String owningService,
            boolean enabled,
            boolean locked
    ) {}
}

