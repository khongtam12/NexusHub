package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.client.MembershipClient;
import iuh.fit.workspaceservice.dto.request.CreateBillingOrderRequest;
import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.billing.*;
import iuh.fit.workspaceservice.repository.billing.*;
import iuh.fit.workspaceservice.service.billing.payment.PaymentProviderRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
}
