package iuh.fit.workspaceservice.dto.response;

import iuh.fit.workspaceservice.model.billing.BillingCycle;

import java.util.List;

public record AdminRevenueStatsResponse(
        String currency,
        int months,
        String timezone,
        boolean includeSandbox,
        long totalOrderValueMinor,
        long totalSubtotalMinor,
        long totalDiscountMinor,
        long totalTaxMinor,
        long paidOrderCount,
        long currentMonthToDateMinor,
        long previousMonthFullMinor,
        Double monthOverMonthChangePct,
        long activePendingPaymentCount,
        long paidProcessingCount,
        long paidProcessingAmountMinor,
        long unfulfilledPaidReviewCount,
        long unfulfilledPaidReviewAmountMinor,
        long recordedRefundOrderCount,
        List<MonthlyPoint> monthlySeries,
        List<PlanBreakdown> byPlan,
        List<CycleBreakdown> byBillingCycle
) {
    public record MonthlyPoint(
            String month,
            long orderValueMinor,
            long subtotalMinor,
            long discountMinor,
            long taxMinor,
            long orderCount
    ) {}

    public record PlanBreakdown(
            String planCode,
            String planName,
            long orderValueMinor,
            long orderCount,
            double sharePercent
    ) {}

    public record CycleBreakdown(
            BillingCycle billingCycle,
            long orderValueMinor,
            long orderCount
    ) {}
}

