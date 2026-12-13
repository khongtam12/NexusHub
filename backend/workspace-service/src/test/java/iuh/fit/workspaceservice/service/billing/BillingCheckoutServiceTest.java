package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.client.MembershipClient;
import iuh.fit.workspaceservice.dto.request.CreateBillingOrderRequest;
import iuh.fit.workspaceservice.dto.request.SubscriptionChangePreviewRequest;
import iuh.fit.workspaceservice.dto.response.SubscriptionChangePreviewResponse;
import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.billing.*;
import iuh.fit.workspaceservice.repository.billing.*;
import iuh.fit.workspaceservice.service.billing.payment.CheckoutCommand;
import iuh.fit.workspaceservice.service.billing.payment.CheckoutResult;
import iuh.fit.workspaceservice.service.billing.payment.PaymentProvider;
import iuh.fit.workspaceservice.service.billing.payment.PaymentProviderRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BillingCheckoutServiceTest {
        @Mock
        BillingOrderRepository orderRepository;
        @Mock
        PaymentTransactionRepository transactionRepository;
        @Mock
        PlanVersionRepository planVersionRepository;
        @Mock
        PlanPriceRepository planPriceRepository;
        @Mock
        TenantSubscriptionRepository tenantSubscriptionRepository;
        @Mock
        SubscriptionService subscriptionService;
        @Mock
        MembershipClient membershipClient;
        @Mock
        PaymentProviderRegistry providerRegistry;
        @Mock
        BillingPaymentSettlementService settlementService;
        @InjectMocks
        BillingCheckoutService service;

        @Test
        void legacyPaymentAttemptDoesNotExposeStoredDiagnostics() {
                var order = BillingOrder.builder().id("order-1").totalMinor(199_000L).build();
                var payment = PaymentTransaction.builder().id("payment-1").attemptNumber(1)
                                .failureCode("SECRET_PROVIDER_CODE").failureMessage("SQLSTATE secret host").build();
                when(orderRepository.findByIdAndTenantId("order-1", "tenant-1")).thenReturn(Optional.of(order));
                when(transactionRepository.findFirstByBillingOrderIdOrderByAttemptNumberDesc("order-1"))
                                .thenReturn(Optional.of(payment));

                var result = service.getOrder("tenant-1", "order-1");
                assertThat(result.latestPayment().failureCode()).isEqualTo("PAYMENT_FAILED");
                assertThat(result.latestPayment().failureMessage()).doesNotContain("SQLSTATE", "secret host");
                assertThat(payment.getFailureMessage()).isEqualTo("SQLSTATE secret host");
        }

        @Test
        void repeatedIdempotencyKeyReturnsExistingOrderWithoutCreatingAnotherCheckout() {
                BillingOrder existing = BillingOrder.builder()
                                .id("order-1")
                                .orderNumber("ORD-20261115-ABC")
                                .type(BillingOrderType.NEW_SUBSCRIPTION)
                                .status(BillingOrderStatus.PENDING_PAYMENT)
                                .billingCycle(BillingCycle.MONTHLY)
                                .totalMinor(199_000L)
                                .currency("VND")
                                .planCodeSnapshot("ADVANCED")
                                .planNameSnapshot("Advanced")
                                .requestedByUserId("user-1")
                                .idempotencyKey("request-1")
                                .fulfillmentError("SQLSTATE: secret database host")
                                .internalDiagnostic("private provider diagnostic")
                                .expiresAt(LocalDateTime.now().plusMinutes(20))
                                .createdAt(LocalDateTime.now())
                                .build();
                when(orderRepository.findByTenantIdAndIdempotencyKey("tenant-1", "request-1"))
                                .thenReturn(Optional.of(existing));
                when(transactionRepository.findFirstByBillingOrderIdOrderByAttemptNumberDesc("order-1"))
                                .thenReturn(Optional.empty());

                var response = service.createOrder("tenant-1", "user-1",
                                new CreateBillingOrderRequest("ADVANCED", BillingCycle.MONTHLY, "VND",
                                                "request-1", false, true));

                assertThat(response.id()).isEqualTo("order-1");
                assertThat(response.totalMinor()).isEqualTo(199_000L);
                assertThat(response.fulfillmentError())
                                .isEqualTo("Your payment requires further review. Please contact support.")
                                .doesNotContain("SQLSTATE", "secret", "private");
                verifyNoInteractions(subscriptionService, planVersionRepository, planPriceRepository,
                                membershipClient, providerRegistry, settlementService);
        }

        @Test
        void cancelMarksUnpaidOrderAndPendingAttemptAsCanceled() {
                BillingOrder order = BillingOrder.builder()
                                .id("order-1")
                                .tenant(Tenant.builder().id("tenant-1").build())
                                .orderNumber("ORD-20261115-ABC")
                                .type(BillingOrderType.NEW_SUBSCRIPTION)
                                .status(BillingOrderStatus.PENDING_PAYMENT)
                                .billingCycle(BillingCycle.MONTHLY)
                                .totalMinor(199_000L)
                                .currency("VND")
                                .planCodeSnapshot("ADVANCED")
                                .planNameSnapshot("Advanced")
                                .expiresAt(LocalDateTime.now().plusMinutes(20))
                                .createdAt(LocalDateTime.now())
                                .build();
                PaymentTransaction payment = PaymentTransaction.builder()
                                .id("payment-1")
                                .billingOrder(order)
                                .provider(PaymentProviderType.MOCK)
                                .status(PaymentTransactionStatus.PENDING)
                                .attemptNumber(1)
                                .amountMinor(199_000L)
                                .currency("VND")
                                .build();
                when(orderRepository.findByIdForUpdate("order-1")).thenReturn(Optional.of(order));
                when(transactionRepository.findFirstByBillingOrderIdOrderByAttemptNumberDesc("order-1"))
                                .thenReturn(Optional.of(payment));

                var response = service.cancel("tenant-1", "order-1");

                assertThat(response.status()).isEqualTo(BillingOrderStatus.CANCELED);
                assertThat(response.canceledAt()).isNotNull();
                assertThat(payment.getStatus()).isEqualTo(PaymentTransactionStatus.CANCELED);
                verify(transactionRepository).save(payment);
                verify(orderRepository).save(order);
        }

        @Test
        void pendingOrderCannotCreateASecondConcurrentPaymentAttempt() {
                BillingOrder order = BillingOrder.builder()
                                .id("order-1")
                                .tenant(Tenant.builder().id("tenant-1").build())
                                .status(BillingOrderStatus.PENDING_PAYMENT)
                                .build();
                when(orderRepository.findByIdAndTenantId("order-1", "tenant-1"))
                                .thenReturn(Optional.of(order));

                assertThatThrownBy(() -> service.retry("tenant-1", "order-1"))
                                .hasMessageContaining("ORDER_CANNOT_BE_RETRIED");
                verifyNoInteractions(providerRegistry);
        }

        @Test
        void replacementCheckoutFlushesCanceledOpenOrderBeforeInsertCanRun() {
                BillingOrder order = BillingOrder.builder()
                                .id("order-1")
                                .status(BillingOrderStatus.PENDING_PAYMENT)
                                .build();
                PaymentTransaction payment = PaymentTransaction.builder()
                                .id("payment-1")
                                .status(PaymentTransactionStatus.PENDING)
                                .build();

                service.cancelOpenOrder(order, payment, LocalDateTime.now());

                assertThat(order.getStatus()).isEqualTo(BillingOrderStatus.CANCELED);
                assertThat(payment.getStatus()).isEqualTo(PaymentTransactionStatus.CANCELED);
                verify(transactionRepository).save(payment);
                verify(orderRepository).saveAndFlush(order);
        }

        @Test
        void blocksNewCheckoutWhenConfirmedPaymentNeedsManualReview() {
                var request = new iuh.fit.workspaceservice.dto.request.CreateBillingOrderRequest(
                                "EXPERT",
                                iuh.fit.workspaceservice.model.billing.BillingCycle.MONTHLY,
                                "VND",
                                "idem-review-1",
                                false,
                                true);
                when(orderRepository.existsUnfulfilledPaidReviewOrder("tenant-1")).thenReturn(true);

                assertThatThrownBy(() -> service.reconcileOpenOrder("tenant-1", request))
                                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                                .hasMessageContaining("PAYMENT_REVIEW_REQUIRED");
                verifyNoInteractions(providerRegistry);
        }

        @Test
        void retryBlockedWhenConfirmedPaymentNeedsManualReview() {
                when(orderRepository.existsUnfulfilledPaidReviewOrder("tenant-1")).thenReturn(true);

                assertThatThrownBy(() -> service.retry("tenant-1", "order-expired-1"))
                                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                                .hasMessageContaining("PAYMENT_REVIEW_REQUIRED");
                verifyNoInteractions(providerRegistry);
        }

        @Test
        void createOrderAppliesDiscountAndVatAndExposesBreakdownSnapshot() {
                ReflectionTestUtils.setField(service, "configuredProvider", PaymentProviderType.MOCK);
                Tenant tenant = Tenant.builder().id("tenant-1").build();
                SubscriptionPlan plan = SubscriptionPlan.builder().id("plan-1").code("ESSENTIAL").name("Essential").build();
                PlanVersion version = PlanVersion.builder().id("ver-1").plan(plan).versionNumber(1).build();
                TenantSubscription subscription = TenantSubscription.builder()
                                .id("sub-1").tenant(tenant).currentPlanVersion(version)
                                .status(SubscriptionStatus.TRIAL).build();
                PlanPrice price = PlanPrice.builder()
                                .id("price-1").planVersion(version).billingCycle(BillingCycle.MONTHLY)
                                .currency("VND").amountMinor(499_000L)
                                .discountPercent(new BigDecimal("10.00"))
                                .taxPercent(new BigDecimal("8.00"))
                                .active(true).build();

                when(orderRepository.findByTenantIdAndIdempotencyKey("tenant-1", "idem-1")).thenReturn(Optional.empty());
                when(tenantSubscriptionRepository.findByTenantIdForUpdate("tenant-1")).thenReturn(Optional.of(subscription));
                when(orderRepository.existsUnfulfilledPaidReviewOrder("tenant-1")).thenReturn(false);
                when(orderRepository.findFirstByTenantIdAndStatusInOrderByCreatedAtDesc(eq("tenant-1"), any()))
                                .thenReturn(Optional.empty());
                when(subscriptionService.previewChange(eq("tenant-1"), any(SubscriptionChangePreviewRequest.class)))
                                .thenReturn(new SubscriptionChangePreviewResponse(
                                                "ESSENTIAL", "ESSENTIAL", "CONVERT_TRIAL_TO_PAID",
                                                BillingCycle.MONTHLY, true, true, List.of()));
                when(planVersionRepository.findFirstByPlanCodeIgnoreCaseAndStatusOrderByVersionNumberDesc(
                                "ESSENTIAL", PlanVersionStatus.PUBLISHED)).thenReturn(Optional.of(version));
                when(planPriceRepository.findByPlanVersionIdAndBillingCycleAndCurrencyIgnoreCaseAndActiveTrue(
                                "ver-1", BillingCycle.MONTHLY, "VND")).thenReturn(Optional.of(price));
                when(orderRepository.save(any(BillingOrder.class))).thenAnswer(inv -> {
                        BillingOrder saved = inv.getArgument(0);
                        saved.setId("order-new-1");
                        return saved;
                });
                when(transactionRepository.save(any(PaymentTransaction.class))).thenAnswer(inv -> inv.getArgument(0));
                PaymentProvider mockProvider = mock(PaymentProvider.class);
                when(mockProvider.type()).thenReturn(PaymentProviderType.MOCK);
                when(mockProvider.createCheckout(any(CheckoutCommand.class))).thenReturn(
                                new CheckoutResult("chk-1", "txn-1", "https://pay.test", "https://qr.test", "ORD123", "BANK", true));
                when(providerRegistry.require(PaymentProviderType.MOCK)).thenReturn(mockProvider);

                var response = service.createOrder("tenant-1", "user-1",
                                new CreateBillingOrderRequest("ESSENTIAL", BillingCycle.MONTHLY, "VND",
                                                "idem-1", false, true, 485_028L));

                assertThat(response.subtotalMinor()).isEqualTo(499_000L);
                assertThat(response.discountMinor()).isEqualTo(49_900L);
                assertThat(response.taxMinor()).isEqualTo(35_928L);
                assertThat(response.totalMinor()).isEqualTo(485_028L);

                ArgumentCaptor<CheckoutCommand> cmdCaptor = ArgumentCaptor.forClass(CheckoutCommand.class);
                verify(mockProvider).createCheckout(cmdCaptor.capture());
                assertThat(cmdCaptor.getValue().amountMinor()).isEqualTo(485_028L);
        }

        @Test
        void createOrderRejectsWithPriceChangedWhenExpectedTotalMismatches() {
                Tenant tenant = Tenant.builder().id("tenant-1").build();
                SubscriptionPlan plan = SubscriptionPlan.builder().id("plan-1").code("ESSENTIAL").name("Essential").build();
                PlanVersion version = PlanVersion.builder().id("ver-1").plan(plan).versionNumber(1).build();
                TenantSubscription subscription = TenantSubscription.builder()
                                .id("sub-1").tenant(tenant).currentPlanVersion(version)
                                .status(SubscriptionStatus.TRIAL).build();
                PlanPrice price = PlanPrice.builder()
                                .id("price-1").planVersion(version).billingCycle(BillingCycle.MONTHLY)
                                .currency("VND").amountMinor(499_000L)
                                .discountPercent(new BigDecimal("10.00"))
                                .taxPercent(new BigDecimal("8.00"))
                                .active(true).build();

                when(orderRepository.findByTenantIdAndIdempotencyKey("tenant-1", "idem-2")).thenReturn(Optional.empty());
                when(tenantSubscriptionRepository.findByTenantIdForUpdate("tenant-1")).thenReturn(Optional.of(subscription));
                when(orderRepository.existsUnfulfilledPaidReviewOrder("tenant-1")).thenReturn(false);
                when(orderRepository.findFirstByTenantIdAndStatusInOrderByCreatedAtDesc(eq("tenant-1"), any()))
                                .thenReturn(Optional.empty());
                when(subscriptionService.previewChange(eq("tenant-1"), any(SubscriptionChangePreviewRequest.class)))
                                .thenReturn(new SubscriptionChangePreviewResponse(
                                                "ESSENTIAL", "ESSENTIAL", "CONVERT_TRIAL_TO_PAID",
                                                BillingCycle.MONTHLY, true, true, List.of()));
                when(planVersionRepository.findFirstByPlanCodeIgnoreCaseAndStatusOrderByVersionNumberDesc(
                                "ESSENTIAL", PlanVersionStatus.PUBLISHED)).thenReturn(Optional.of(version));
                when(planPriceRepository.findByPlanVersionIdAndBillingCycleAndCurrencyIgnoreCaseAndActiveTrue(
                                "ver-1", BillingCycle.MONTHLY, "VND")).thenReturn(Optional.of(price));

                assertThatThrownBy(() -> service.createOrder("tenant-1", "user-1",
                                new CreateBillingOrderRequest("ESSENTIAL", BillingCycle.MONTHLY, "VND",
                                                "idem-2", false, true, 499_000L)))
                                .isInstanceOf(ResponseStatusException.class)
                                .hasMessageContaining("PRICE_CHANGED");
                verifyNoInteractions(providerRegistry);
        }

        @Test
        void openPendingOrderIsPreservedWithOriginalSnapshotWhenTotalMatches() {
                BillingOrder open = BillingOrder.builder()
                                .id("order-open-1")
                                .orderNumber("ORD-20261213-OLD")
                                .type(BillingOrderType.TRIAL_CONVERSION)
                                .status(BillingOrderStatus.PENDING_PAYMENT)
                                .planCodeSnapshot("ESSENTIAL")
                                .planNameSnapshot("Essential")
                                .billingCycle(BillingCycle.MONTHLY)
                                .subtotalMinor(499_000L)
                                .discountMinor(0L)
                                .taxMinor(0L)
                                .totalMinor(499_000L)
                                .currency("VND")
                                .renewEarly(false)
                                .applyImmediately(true)
                                .expiresAt(LocalDateTime.now(ZoneOffset.UTC).plusMinutes(20))
                                .build();
                when(orderRepository.existsUnfulfilledPaidReviewOrder("tenant-1")).thenReturn(false);
                when(orderRepository.findFirstByTenantIdAndStatusInOrderByCreatedAtDesc(eq("tenant-1"), any()))
                                .thenReturn(Optional.of(open));
                when(transactionRepository.findFirstByBillingOrderIdOrderByAttemptNumberDesc("order-open-1"))
                                .thenReturn(Optional.empty());

                var result = service.reconcileOpenOrder("tenant-1",
                                new CreateBillingOrderRequest("ESSENTIAL", BillingCycle.MONTHLY, "VND",
                                                "idem-new", false, true, 499_000L));

                assertThat(result).isNotNull();
                assertThat(result.id()).isEqualTo("order-open-1");
                assertThat(result.subtotalMinor()).isEqualTo(499_000L);
                assertThat(result.discountMinor()).isEqualTo(0L);
                assertThat(result.taxMinor()).isEqualTo(0L);
                assertThat(result.totalMinor()).isEqualTo(499_000L);
                verifyNoInteractions(providerRegistry);
        }

        @Test
        void openPendingOrderWithDifferentExpectedTotalReturnsConflictWithoutAutoCanceling() {
                BillingOrder open = BillingOrder.builder()
                                .id("order-open-1")
                                .orderNumber("ORD-20261213-OLD")
                                .type(BillingOrderType.TRIAL_CONVERSION)
                                .status(BillingOrderStatus.PENDING_PAYMENT)
                                .planCodeSnapshot("ESSENTIAL")
                                .planNameSnapshot("Essential")
                                .billingCycle(BillingCycle.MONTHLY)
                                .subtotalMinor(499_000L)
                                .discountMinor(0L)
                                .taxMinor(0L)
                                .totalMinor(499_000L)
                                .currency("VND")
                                .renewEarly(false)
                                .applyImmediately(true)
                                .expiresAt(LocalDateTime.now(ZoneOffset.UTC).plusMinutes(20))
                                .build();
                when(orderRepository.existsUnfulfilledPaidReviewOrder("tenant-1")).thenReturn(false);
                when(orderRepository.findFirstByTenantIdAndStatusInOrderByCreatedAtDesc(eq("tenant-1"), any()))
                                .thenReturn(Optional.of(open));
                when(transactionRepository.findFirstByBillingOrderIdOrderByAttemptNumberDesc("order-open-1"))
                                .thenReturn(Optional.empty());

                assertThatThrownBy(() -> service.reconcileOpenOrder("tenant-1",
                                new CreateBillingOrderRequest("ESSENTIAL", BillingCycle.MONTHLY, "VND",
                                                "idem-new-2", false, true, 485_028L)))
                                .isInstanceOf(ResponseStatusException.class)
                                .hasMessageContaining("OPEN_ORDER_PRICE_MISMATCH");
                assertThat(open.getStatus()).isEqualTo(BillingOrderStatus.PENDING_PAYMENT);
                verifyNoInteractions(providerRegistry);
        }
}
