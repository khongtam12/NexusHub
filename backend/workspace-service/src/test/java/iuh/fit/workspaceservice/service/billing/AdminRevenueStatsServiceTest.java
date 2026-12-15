package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.controller.AdminPlanController;
import iuh.fit.workspaceservice.dto.response.AdminRevenueStatsResponse;
import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.TenantMode;
import iuh.fit.workspaceservice.model.TenantStatus;
import iuh.fit.workspaceservice.model.billing.*;
import iuh.fit.workspaceservice.repository.TenantRepository;
import iuh.fit.workspaceservice.repository.billing.*;
import iuh.fit.workspaceservice.security.AdminActor;
import iuh.fit.workspaceservice.security.AdminSystemRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class AdminRevenueStatsServiceTest {

    @Autowired
    private BillingOrderRepository orderRepository;
    @Autowired
    private PaymentTransactionRepository transactionRepository;
    @Autowired
    private TenantRepository tenantRepository;
    @Autowired
    private SubscriptionPlanRepository planRepository;
    @Autowired
    private PlanVersionRepository versionRepository;
    @Autowired
    private PlanPriceRepository priceRepository;
    @Autowired
    private TenantSubscriptionRepository subscriptionRepository;
    @Autowired
    private AdminPlanController adminPlanController;

    private Tenant tenant;
    private TenantSubscription subscription;
    private PlanVersion expertVersion;
    private PlanPrice expertMonthlyPrice;

    @BeforeEach
    void setUp() {
        transactionRepository.deleteAll();
        orderRepository.deleteAll();

        tenant = tenantRepository.save(Tenant.builder()
                .name("Revenue Test Workspace")
                .slug("rev-test-" + UUID.randomUUID().toString().substring(0, 8))
                .status(TenantStatus.ACTIVE)
                .activeMode(TenantMode.RAG_MODE)
                .build());

        SubscriptionPlan plan = planRepository.findByCodeIgnoreCase("EXPERT")
                .orElseGet(() -> planRepository.save(SubscriptionPlan.builder()
                        .code("EXPERT")
                        .name("Expert")
                        .description("Expert plan")
                        .tierRank(3)
                        .active(true)
                        .build()));

        expertVersion = versionRepository
                .findFirstByPlanCodeIgnoreCaseAndStatusOrderByVersionNumberDesc("EXPERT", PlanVersionStatus.PUBLISHED)
                .orElseGet(() -> versionRepository.save(PlanVersion.builder()
                        .plan(plan)
                        .versionNumber(1)
                        .status(PlanVersionStatus.PUBLISHED)
                        .build()));

        expertMonthlyPrice = priceRepository
                .findByPlanVersionIdAndBillingCycleAndCurrencyIgnoreCaseAndActiveTrue(
                        expertVersion.getId(), BillingCycle.MONTHLY, "VND")
                .orElseGet(() -> priceRepository.save(PlanPrice.builder()
                        .planVersion(expertVersion)
                        .billingCycle(BillingCycle.MONTHLY)
                        .currency("VND")
                        .amountMinor(2_990_000L)
                        .discountPercent(BigDecimal.ZERO)
                        .taxPercent(BigDecimal.ZERO)
                        .active(true)
                        .build()));

        subscription = subscriptionRepository.save(TenantSubscription.builder()
                .tenant(tenant)
                .currentPlanVersion(expertVersion)
                .status(SubscriptionStatus.ACTIVE)
                .billingCycle(BillingCycle.MONTHLY)
                .currentPeriodStart(LocalDateTime.of(2026, 12, 1, 0, 0))
                .currentPeriodEnd(LocalDateTime.of(2027, 1, 1, 0, 0))
                .build());
    }

    @Test
    void excludesMockSandboxAndOtherCurrenciesAndDeduplicatesMultipleAttempts() {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-15T05:00:00Z"), ZoneOffset.UTC);
        AdminRevenueStatsService service = new AdminRevenueStatsService(orderRepository, fixedClock);

        // 1. Real PAID & fulfilled VND order with 2 attempts (1 FAILED, 1 SUCCEEDED) -> counted ONCE
        LocalDateTime paidAt = LocalDateTime.of(2026, 12, 10, 10, 0);
        BillingOrder realOrder = saveOrder(
                BillingOrderStatus.PAID, "VND", 2_990_000L, 299_000L, 215_280L, 2_906_280L,
                paidAt, paidAt.plusSeconds(5), paidAt.plusMinutes(30));
        saveTx(realOrder, 1, PaymentProviderType.APIPAY, PaymentTransactionStatus.FAILED, false);
        saveTx(realOrder, 2, PaymentProviderType.APIPAY, PaymentTransactionStatus.SUCCEEDED, false);

        // 2. PAID MOCK order -> excluded always
        BillingOrder mockOrder = saveOrder(
                BillingOrderStatus.PAID, "VND", 1_000_000L, 0L, 0L, 1_000_000L,
                paidAt, paidAt.plusSeconds(5), paidAt.plusMinutes(30));
        saveTx(mockOrder, 1, PaymentProviderType.MOCK, PaymentTransactionStatus.SUCCEEDED, false);

        // 3. PAID APIPAY sandbox order -> excluded when includeSandbox=false, included when true
        BillingOrder sandboxOrder = saveOrder(
                BillingOrderStatus.PAID, "VND", 499_000L, 0L, 0L, 499_000L,
                paidAt, paidAt.plusSeconds(5), paidAt.plusMinutes(30));
        saveTx(sandboxOrder, 1, PaymentProviderType.APIPAY, PaymentTransactionStatus.SUCCEEDED, true);

        // 4. PAID real USD order -> isolated from VND
        BillingOrder usdOrder = saveOrder(
                BillingOrderStatus.PAID, "USD", 9900L, 0L, 0L, 9900L,
                paidAt, paidAt.plusSeconds(5), paidAt.plusMinutes(30));
        saveTx(usdOrder, 1, PaymentProviderType.STRIPE, PaymentTransactionStatus.SUCCEEDED, false);

        AdminRevenueStatsResponse prodStats = service.getPaidOrderStats(6, "VND", false);
        assertThat(prodStats.paidOrderCount()).isEqualTo(1L);
        assertThat(prodStats.totalSubtotalMinor()).isEqualTo(2_990_000L);
        assertThat(prodStats.totalDiscountMinor()).isEqualTo(299_000L);
        assertThat(prodStats.totalTaxMinor()).isEqualTo(215_280L);
        assertThat(prodStats.totalOrderValueMinor()).isEqualTo(2_906_280L);
        assertThat(prodStats.byPlan()).hasSize(1);
        assertThat(prodStats.byPlan().get(0).sharePercent()).isEqualTo(100.0);

        AdminRevenueStatsResponse withSandbox = service.getPaidOrderStats(6, "VND", true);
        assertThat(withSandbox.paidOrderCount()).isEqualTo(2L);
        assertThat(withSandbox.totalOrderValueMinor()).isEqualTo(2_906_280L + 499_000L);
    }

    @Test
    void separatesProcessingReviewActivePendingAndRefundedOrdersWithSandboxScope() {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-15T05:00:00Z"), ZoneOffset.UTC);
        AdminRevenueStatsService service = new AdminRevenueStatsService(orderRepository, fixedClock);
        LocalDateTime nowUtc = LocalDateTime.of(2026, 12, 15, 5, 0);

        // Paid PROCESSING (e.g. deferred while suspended) with real SUCCEEDED tx -> processing bucket, NOT main KPI
        BillingOrder paidProcessing = saveOrder(
                BillingOrderStatus.PROCESSING, "VND", 2_990_000L, 0L, 0L, 2_990_000L,
                nowUtc.minusHours(1), null, nowUtc.plusMinutes(30));
        saveTx(paidProcessing, 1, PaymentProviderType.APIPAY, PaymentTransactionStatus.SUCCEEDED, false);

        // Paid but unfulfilled NEEDS_REVIEW with real SUCCEEDED tx -> review bucket, NOT main KPI
        BillingOrder paidReview = saveOrder(
                BillingOrderStatus.NEEDS_REVIEW, "VND", 499_000L, 0L, 0L, 499_000L,
                nowUtc.minusHours(2), null, nowUtc.plusMinutes(30));
        saveTx(paidReview, 1, PaymentProviderType.APIPAY, PaymentTransactionStatus.SUCCEEDED, false);

        // NEEDS_REVIEW without paidAt -> NOT counted as paid awaiting review
        saveOrder(BillingOrderStatus.NEEDS_REVIEW, "VND", 499_000L, 0L, 0L, 499_000L,
                null, null, nowUtc.plusMinutes(30));

        // Active PENDING_PAYMENT (real, expires in future) -> counted in prod
        BillingOrder activePending = saveOrder(BillingOrderStatus.PENDING_PAYMENT, "VND", 499_000L, 0L, 0L, 499_000L,
                null, null, nowUtc.plusMinutes(15));
        saveTx(activePending, 1, PaymentProviderType.APIPAY, PaymentTransactionStatus.PENDING, false);

        // Active PENDING_PAYMENT (sandbox) -> excluded in prod, counted when includeSandbox=true
        BillingOrder sandboxPending = saveOrder(BillingOrderStatus.PENDING_PAYMENT, "VND", 499_000L, 0L, 0L, 499_000L,
                null, null, nowUtc.plusMinutes(15));
        saveTx(sandboxPending, 1, PaymentProviderType.APIPAY, PaymentTransactionStatus.PENDING, true);

        // Expired PENDING_PAYMENT (expires in past) -> NOT counted as active pending
        BillingOrder expiredPending = saveOrder(BillingOrderStatus.PENDING_PAYMENT, "VND", 499_000L, 0L, 0L, 499_000L,
                null, null, nowUtc.minusMinutes(5));
        saveTx(expiredPending, 1, PaymentProviderType.APIPAY, PaymentTransactionStatus.PENDING, false);

        // REFUNDED order (real) -> counted in prod
        BillingOrder refunded = saveOrder(
                BillingOrderStatus.REFUNDED, "VND", 1_290_000L, 0L, 0L, 1_290_000L,
                nowUtc.minusDays(1), null, nowUtc.plusMinutes(30));
        saveTx(refunded, 1, PaymentProviderType.APIPAY, PaymentTransactionStatus.SUCCEEDED, false);

        // REFUNDED order (sandbox) -> excluded in prod, counted when includeSandbox=true
        BillingOrder sandboxRefunded = saveOrder(
                BillingOrderStatus.REFUNDED, "VND", 499_000L, 0L, 0L, 499_000L,
                nowUtc.minusDays(1), null, nowUtc.plusMinutes(30));
        saveTx(sandboxRefunded, 1, PaymentProviderType.APIPAY, PaymentTransactionStatus.SUCCEEDED, true);

        AdminRevenueStatsResponse prodStats = service.getPaidOrderStats(6, "VND", false);
        assertThat(prodStats.paidOrderCount()).isZero();
        assertThat(prodStats.totalOrderValueMinor()).isZero();
        assertThat(prodStats.paidProcessingCount()).isEqualTo(1L);
        assertThat(prodStats.paidProcessingAmountMinor()).isEqualTo(2_990_000L);
        assertThat(prodStats.unfulfilledPaidReviewCount()).isEqualTo(1L);
        assertThat(prodStats.unfulfilledPaidReviewAmountMinor()).isEqualTo(499_000L);
        assertThat(prodStats.activePendingPaymentCount()).isEqualTo(1L);
        assertThat(prodStats.recordedRefundOrderCount()).isEqualTo(1L);

        AdminRevenueStatsResponse withSandbox = service.getPaidOrderStats(6, "VND", true);
        assertThat(withSandbox.activePendingPaymentCount()).isEqualTo(2L);
        assertThat(withSandbox.recordedRefundOrderCount()).isEqualTo(2L);
    }

    @Test
    void bucketsMidnightVietnamBoundaryIntoCorrectLocalMonth() {
        // 2026-12-15 12:00 Asia/Ho_Chi_Minh
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-15T05:00:00Z"), ZoneOffset.UTC);
        AdminRevenueStatsService service = new AdminRevenueStatsService(orderRepository, fixedClock);

        // 2026-11-30 17:30 UTC == 2026-12-01 00:30 Asia/Ho_Chi_Minh -> belongs to 2026-12
        LocalDateTime decOrderPaidUtc = LocalDateTime.of(2026, 11, 30, 17, 30);
        BillingOrder decOrder = saveOrder(
                BillingOrderStatus.PAID, "VND", 2_000_000L, 0L, 0L, 2_000_000L,
                decOrderPaidUtc, decOrderPaidUtc.plusSeconds(5), decOrderPaidUtc.plusMinutes(30));
        saveTx(decOrder, 1, PaymentProviderType.APIPAY, PaymentTransactionStatus.SUCCEEDED, false);

        // 2026-11-30 16:59 UTC == 2026-11-30 23:59 Asia/Ho_Chi_Minh -> belongs to 2026-11
        LocalDateTime novOrderPaidUtc = LocalDateTime.of(2026, 11, 30, 16, 59);
        BillingOrder novOrder = saveOrder(
                BillingOrderStatus.PAID, "VND", 1_000_000L, 0L, 0L, 1_000_000L,
                novOrderPaidUtc, novOrderPaidUtc.plusSeconds(5), novOrderPaidUtc.plusMinutes(30));
        saveTx(novOrder, 1, PaymentProviderType.APIPAY, PaymentTransactionStatus.SUCCEEDED, false);

        AdminRevenueStatsResponse stats = service.getPaidOrderStats(6, "VND", false);
        assertThat(stats.currentMonthToDateMinor()).isEqualTo(2_000_000L);
        assertThat(stats.previousMonthFullMinor()).isEqualTo(1_000_000L);
        assertThat(stats.monthOverMonthChangePct()).isEqualTo(100.0);
        assertThat(stats.monthlySeries()).hasSize(6);
        assertThat(stats.monthlySeries().get(4).month()).isEqualTo("2026-11");
        assertThat(stats.monthlySeries().get(4).orderValueMinor()).isEqualTo(1_000_000L);
        assertThat(stats.monthlySeries().get(5).month()).isEqualTo("2026-12");
        assertThat(stats.monthlySeries().get(5).orderValueMinor()).isEqualTo(2_000_000L);
        assertThat(stats.monthlySeries().get(0).orderValueMinor()).isZero();
    }

    @Test
    void supportAdminGetsForbiddenOnRevenueStatsEndpoint() {
        AdminActor supportAdmin = new AdminActor(
                "support-1", "support@nexushub.local", AdminSystemRole.SUPPORT_ADMIN);

        assertThatThrownBy(() -> adminPlanController.getRevenueStats(6, "VND", false, supportAdmin))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.FORBIDDEN));
    }

    private BillingOrder saveOrder(
            BillingOrderStatus status,
            String currency,
            long subtotal,
            long discount,
            long tax,
            long total,
            LocalDateTime paidAt,
            LocalDateTime fulfilledAt,
            LocalDateTime expiresAt) {
        return orderRepository.saveAndFlush(BillingOrder.builder()
                .tenant(tenant)
                .tenantSubscription(subscription)
                .targetPlanVersion(expertVersion)
                .planPrice(expertMonthlyPrice)
                .orderNumber("ORD-TEST-" + UUID.randomUUID().toString().substring(0, 8))
                .type(BillingOrderType.NEW_SUBSCRIPTION)
                .status(status)
                .billingCycle(BillingCycle.MONTHLY)
                .subtotalMinor(subtotal)
                .discountMinor(discount)
                .taxMinor(tax)
                .totalMinor(total)
                .currency(currency)
                .planCodeSnapshot("EXPERT")
                .planNameSnapshot("Expert")
                .planVersionSnapshot(1)
                .priceSnapshotMinor(subtotal)
                .idempotencyKey("idem-" + UUID.randomUUID())
                .requestedByUserId("user-1")
                .paidAt(paidAt)
                .fulfilledAt(fulfilledAt)
                .expiresAt(expiresAt)
                .build());
    }

    private void saveTx(
            BillingOrder order,
            int attempt,
            PaymentProviderType provider,
            PaymentTransactionStatus status,
            boolean sandbox) {
        transactionRepository.saveAndFlush(PaymentTransaction.builder()
                .billingOrder(order)
                .provider(provider)
                .status(status)
                .attemptNumber(attempt)
                .amountMinor(order.getTotalMinor())
                .currency(order.getCurrency())
                .providerSandbox(sandbox)
                .build());
    }
}
