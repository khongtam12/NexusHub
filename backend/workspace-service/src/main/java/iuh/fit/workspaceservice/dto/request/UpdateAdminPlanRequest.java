package iuh.fit.workspaceservice.dto.request;

import iuh.fit.workspaceservice.model.billing.BillingCycle;

import java.math.BigDecimal;
import java.util.List;

public record UpdateAdminPlanRequest(
        String name,
        String description,
        Boolean active,
        List<PriceUpdate> prices,
        List<QuotaUpdate> quotas,
        List<FeatureUpdate> features,
        String reason
) {
    public record PriceUpdate(
            BillingCycle billingCycle,
            String currency,
            Long amountMinor,
            BigDecimal discountPercent,
            BigDecimal taxPercent,
            Boolean active
    ) {}

    public record QuotaUpdate(
            String quotaKey,
            Long limitValue,
            Boolean unlimited
    ) {}

    public record FeatureUpdate(
            String featureKey,
            Boolean enabled
    ) {}
}

