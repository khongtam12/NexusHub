package iuh.fit.workspaceservice.service.billing.apipay;

import iuh.fit.workspaceservice.model.billing.*;
import iuh.fit.workspaceservice.repository.billing.AiCreditTopupOrderRepository;
import iuh.fit.workspaceservice.repository.billing.AiCreditTopupPaymentTransactionRepository;
import iuh.fit.workspaceservice.service.billing.AiCreditTopupService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TopupWebhookHandlerTest {

    @Mock
    private AiCreditTopupOrderRepository orderRepository;
    @Mock
    private AiCreditTopupPaymentTransactionRepository transactionRepository;
    @Mock
    private AiCreditTopupService topupService;

    private TopupWebhookHandler handler;

    @BeforeEach
    void setUp() {
        handler = new TopupWebhookHandler(orderRepository, transactionRepository, topupService);
    }

    @Test
    void extractTopupOrderNumber_parsesCanonicalFormat() {
        assertEquals("TOP-20261220-A1B2C3D4",
                TopupWebhookHandler.extractTopupOrderNumber("Thanh toan TOP-20261220-a1b2c3d4 ok"));
        assertEquals("TOP-20261220-A1B2C3D4",
                TopupWebhookHandler.extractTopupOrderNumber("TOP20261220A1B2C3D4"));
        assertNull(TopupWebhookHandler.extractTopupOrderNumber("ORD-20261220-A1B2C3D4"));
    }

    @Test
    void handleTopupPayment_validPendingOrder_settlesPaid() {
        AiCreditTopupOrder order = pendingOrder();
        when(orderRepository.findByOrderNumberForUpdate(order.getOrderNumber())).thenReturn(Optional.of(order));
        when(transactionRepository.findByProviderAndProviderTransactionId(PaymentProviderType.APIPAY, "tx-1"))
                .thenReturn(Optional.empty());

        TopupWebhookHandler.HandleResult result = handler.handleTopupPayment(
                order.getOrderNumber(), "evt-1", "tx-1", 250_000L, "bank-1", true, "{}");

        assertEquals(PaymentWebhookStatus.PROCESSED, result.webhookStatus());
        verify(topupService).settlePaidOrder(
                eq(order), eq(PaymentProviderType.APIPAY), eq("tx-1"), eq("evt-1"),
                eq(250_000L), eq("{}"), any(LocalDateTime.class));
    }

    @Test
    void handleTopupPayment_amountMismatch_marksManualReviewWithoutGrant() {
        AiCreditTopupOrder order = pendingOrder();
        when(orderRepository.findByOrderNumberForUpdate(order.getOrderNumber())).thenReturn(Optional.of(order));
        when(transactionRepository.findByProviderAndProviderTransactionId(PaymentProviderType.APIPAY, "tx-2"))
                .thenReturn(Optional.empty());

        TopupWebhookHandler.HandleResult result = handler.handleTopupPayment(
                order.getOrderNumber(), "evt-2", "tx-2", 200_000L, "bank-1", true, "{}");

        assertEquals(PaymentWebhookStatus.REJECTED, result.webhookStatus());
        assertEquals(TopupOrderStatus.MANUAL_REVIEW, order.getStatus());
        verify(topupService, never()).settlePaidOrder(any(), any(), any(), any(), anyLong(), any(), any());

        ArgumentCaptor<AiCreditTopupPaymentTransaction> txCaptor =
                ArgumentCaptor.forClass(AiCreditTopupPaymentTransaction.class);
        verify(transactionRepository).save(txCaptor.capture());
        assertEquals(TopupPaymentTransactionStatus.AMOUNT_MISMATCH, txCaptor.getValue().getStatus());
    }

    @Test
    void handleTopupPayment_latePayment_marksManualReviewWithoutGrant() {
        AiCreditTopupOrder order = pendingOrder();
        order.setPaymentExpiresAt(LocalDateTime.now(ZoneOffset.UTC).minusMinutes(2));
        when(orderRepository.findByOrderNumberForUpdate(order.getOrderNumber())).thenReturn(Optional.of(order));
        when(transactionRepository.findByProviderAndProviderTransactionId(PaymentProviderType.APIPAY, "tx-3"))
                .thenReturn(Optional.empty());

        TopupWebhookHandler.HandleResult result = handler.handleTopupPayment(
                order.getOrderNumber(), "evt-3", "tx-3", 250_000L, "bank-1", true, "{}");

        assertEquals(PaymentWebhookStatus.PROCESSED, result.webhookStatus());
        assertEquals(TopupOrderStatus.MANUAL_REVIEW, order.getStatus());
        verify(topupService, never()).settlePaidOrder(any(), any(), any(), any(), anyLong(), any(), any());

        ArgumentCaptor<AiCreditTopupPaymentTransaction> txCaptor =
                ArgumentCaptor.forClass(AiCreditTopupPaymentTransaction.class);
        verify(transactionRepository).save(txCaptor.capture());
        assertEquals(TopupPaymentTransactionStatus.LATE_PAYMENT, txCaptor.getValue().getStatus());
    }

    @Test
    void handleTopupPayment_duplicatePaymentOnPaidOrder_keepsPaidAndGrantsNothing() {
        AiCreditTopupOrder order = pendingOrder();
        order.setStatus(TopupOrderStatus.PAID);
        when(orderRepository.findByOrderNumberForUpdate(order.getOrderNumber())).thenReturn(Optional.of(order));
        when(transactionRepository.findByProviderAndProviderTransactionId(PaymentProviderType.APIPAY, "tx-dup"))
                .thenReturn(Optional.empty());

        TopupWebhookHandler.HandleResult result = handler.handleTopupPayment(
                order.getOrderNumber(), "evt-dup", "tx-dup", 250_000L, "bank-1", true, "{}");

        assertEquals(PaymentWebhookStatus.PROCESSED, result.webhookStatus());
        assertEquals(TopupOrderStatus.PAID, order.getStatus());
        verify(topupService, never()).settlePaidOrder(any(), any(), any(), any(), anyLong(), any(), any());

        ArgumentCaptor<AiCreditTopupPaymentTransaction> txCaptor =
                ArgumentCaptor.forClass(AiCreditTopupPaymentTransaction.class);
        verify(transactionRepository).save(txCaptor.capture());
        assertEquals(TopupPaymentTransactionStatus.DUPLICATE_PAYMENT, txCaptor.getValue().getStatus());
    }

    private AiCreditTopupOrder pendingOrder() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        return AiCreditTopupOrder.builder()
                .id("ord-1")
                .orderNumber("TOP-20261220-A1B2C3D4")
                .tenantId("t1")
                .creditsAmount(5_000L)
                .unitPricePer1kVndSnapshot(50_000L)
                .amountVnd(250_000L)
                .currency("VND")
                .billingPeriodStart(now.minusDays(3))
                .grantExpiresAtSnapshot(now.plusDays(27))
                .paymentExpiresAt(now.plusMinutes(10))
                .status(TopupOrderStatus.PENDING)
                .paymentProvider(PaymentProviderType.APIPAY)
                .bankPublicId("bank-1")
                .providerSandbox(true)
                .build();
    }
}

