package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.dto.response.AdminRevenueStatsResponse;
import iuh.fit.workspaceservice.model.billing.BillingOrderStatus;
import iuh.fit.workspaceservice.repository.billing.BillingOrderRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class AdminRevenueStatsService {

    public static final ZoneId REPORT_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int MIN_MONTHS = 1;
    private static final int MAX_MONTHS = 12;

    private final BillingOrderRepository orderRepository;
    private final Clock clock;

    @Autowired
    public AdminRevenueStatsService(BillingOrderRepository orderRepository) {
        this(orderRepository, Clock.systemUTC());
    }

    AdminRevenueStatsService(BillingOrderRepository orderRepository, Clock clock) {
        this.orderRepository = orderRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AdminRevenueStatsResponse getPaidOrderStats(
            int requestedMonths, String requestedCurrency, boolean includeSandbox) {
        int months = Math.min(MAX_MONTHS, Math.max(MIN_MONTHS, requestedMonths));
        String currency = (requestedCurrency == null || requestedCurrency.isBlank())
                ? "VND"
                : requestedCurrency.trim().toUpperCase(Locale.ROOT);

        Instant nowInstant = clock.instant();
        LocalDateTime nowUtc = LocalDateTime.ofInstant(nowInstant, ZoneOffset.UTC);
        YearMonth currentYm = YearMonth.from(nowInstant.atZone(REPORT_ZONE));
        YearMonth previousYm = currentYm.minusMonths(1);

        BillingOrderRepository.OrderValueAggregate allTime =
                orderRepository.summarizePaidFulfilled(currency, includeSandbox);
        long totalOrderValueMinor = safeLong(allTime == null ? null : allTime.getTotalMinor());
        long totalSubtotalMinor = safeLong(allTime == null ? null : allTime.getSubtotalMinor());
        long totalDiscountMinor = safeLong(allTime == null ? null : allTime.getDiscountMinor());
        long totalTaxMinor = safeLong(allTime == null ? null : allTime.getTaxMinor());
        long paidOrderCount = allTime == null ? 0L : allTime.getOrderCount();

        BillingOrderRepository.OrderValueAggregate currentMonthAgg =
                orderRepository.summarizePaidFulfilledInRange(
                        currency, includeSandbox, toUtcStart(currentYm), toUtcStart(currentYm.plusMonths(1)));
        BillingOrderRepository.OrderValueAggregate previousMonthAgg =
                orderRepository.summarizePaidFulfilledInRange(
                        currency, includeSandbox, toUtcStart(previousYm), toUtcStart(currentYm));

        long currentMonthToDateMinor = safeLong(currentMonthAgg == null ? null : currentMonthAgg.getTotalMinor());
        long previousMonthFullMinor = safeLong(previousMonthAgg == null ? null : previousMonthAgg.getTotalMinor());
        Double monthOverMonthChangePct = previousMonthFullMinor > 0
                ? Math.round(((currentMonthToDateMinor - previousMonthFullMinor) * 1000.0) / previousMonthFullMinor) / 10.0
                : null;

        List<AdminRevenueStatsResponse.MonthlyPoint> monthlySeries = new ArrayList<>(months);
        for (int offset = months - 1; offset >= 0; offset--) {
            YearMonth ym = currentYm.minusMonths(offset);
            BillingOrderRepository.OrderValueAggregate agg;
            if (ym.equals(currentYm)) {
                agg = currentMonthAgg;
            } else if (ym.equals(previousYm)) {
                agg = previousMonthAgg;
            } else {
                agg = orderRepository.summarizePaidFulfilledInRange(
                        currency, includeSandbox, toUtcStart(ym), toUtcStart(ym.plusMonths(1)));
            }
            monthlySeries.add(new AdminRevenueStatsResponse.MonthlyPoint(
                    ym.toString(),
                    safeLong(agg == null ? null : agg.getTotalMinor()),
                    safeLong(agg == null ? null : agg.getSubtotalMinor()),
                    safeLong(agg == null ? null : agg.getDiscountMinor()),
                    safeLong(agg == null ? null : agg.getTaxMinor()),
                    agg == null ? 0L : agg.getOrderCount()));
        }

        List<AdminRevenueStatsResponse.PlanBreakdown> byPlan = orderRepository
                .summarizePaidFulfilledByPlan(currency, includeSandbox)
                .stream()
                .map(row -> {
                    long value = safeLong(row.getTotalMinor());
                    double share = totalOrderValueMinor > 0
                            ? Math.round((value * 1000.0) / totalOrderValueMinor) / 10.0
                            : 0.0;
                    return new AdminRevenueStatsResponse.PlanBreakdown(
                            row.getPlanCode(),
                            row.getPlanName() != null ? row.getPlanName() : row.getPlanCode(),
                            value,
                            row.getOrderCount(),
                            share);
                })
                .toList();

        List<AdminRevenueStatsResponse.CycleBreakdown> byBillingCycle = orderRepository
                .summarizePaidFulfilledByCycle(currency, includeSandbox)
                .stream()
                .map(row -> new AdminRevenueStatsResponse.CycleBreakdown(
                        row.getBillingCycle(),
                        safeLong(row.getTotalMinor()),
                        row.getOrderCount()))
                .toList();

        BillingOrderRepository.ReviewOrderAggregate processingAgg =
                orderRepository.summarizeUnfulfilledPaidByStatus(
                        BillingOrderStatus.PROCESSING, currency, includeSandbox);
        long paidProcessingCount = processingAgg == null ? 0L : processingAgg.getOrderCount();
        long paidProcessingAmountMinor = safeLong(processingAgg == null ? null : processingAgg.getTotalMinor());

        BillingOrderRepository.ReviewOrderAggregate reviewAgg =
                orderRepository.summarizeUnfulfilledPaidByStatus(
                        BillingOrderStatus.NEEDS_REVIEW, currency, includeSandbox);
        long unfulfilledPaidReviewCount = reviewAgg == null ? 0L : reviewAgg.getOrderCount();
        long unfulfilledPaidReviewAmountMinor = safeLong(reviewAgg == null ? null : reviewAgg.getTotalMinor());

        long activePendingPaymentCount = orderRepository.countActivePendingPayment(
                currency, includeSandbox, nowUtc);
        long recordedRefundOrderCount = orderRepository.countRecordedRefunds(
                currency, includeSandbox);

        return new AdminRevenueStatsResponse(
                currency,
                months,
                REPORT_ZONE.getId(),
                includeSandbox,
                totalOrderValueMinor,
                totalSubtotalMinor,
                totalDiscountMinor,
                totalTaxMinor,
                paidOrderCount,
                currentMonthToDateMinor,
                previousMonthFullMinor,
                monthOverMonthChangePct,
                activePendingPaymentCount,
                paidProcessingCount,
                paidProcessingAmountMinor,
                unfulfilledPaidReviewCount,
                unfulfilledPaidReviewAmountMinor,
                recordedRefundOrderCount,
                monthlySeries,
                byPlan,
                byBillingCycle);
    }

    private static LocalDateTime toUtcStart(YearMonth ym) {
        return ym.atDay(1).atStartOfDay(REPORT_ZONE).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    private static long safeLong(Long value) {
        return value == null ? 0L : value;
    }
}

