package iuh.fit.workspaceservice.dto.response;

import iuh.fit.workspaceservice.model.billing.BillingCycle;

import java.util.List;
import java.util.Map;

public record PlanCatalogResponse(
        String code,
        String name,
        String description,
        int tierRank,
        int version,
        boolean purchaseReady,
        List<Price> prices,
        Map<String, Boolean> features,
        Map<String, Quota> quotas
) {
    public record Price(BillingCycle billingCycle, String currency, long amountMinor) {}
    public record Quota(Long limit, boolean unlimited, String unit) {}
}
