package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.billing.*;
import iuh.fit.workspaceservice.repository.billing.BillingOrderRepository;
import iuh.fit.workspaceservice.repository.billing.PaymentTransactionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BillingPaymentSettlementServiceTest {
    @Mock BillingOrderRepository orderRepository;
    @Mock PaymentTransactionRepository transactionRepository;
    @InjectMocks BillingPaymentSettlementService service;

    @Test
    void successfulPaymentIsPersistedBeforeSubscriptionFulfillment() {
        BillingOrder order = payableOrder(LocalDateTime.now(ZoneOffset.UTC).plusMinutes(10));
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
        when(orderRepository.save(order)).thenReturn(order);

        BillingOrder settled = service.settleMockPayment("tenant-1", "order-1");

        assertThat(settled.getStatus()).isEqualTo(BillingOrderStatus.PAID);
        assertThat(settled.getPaidAt()).isNotNull();
        assertThat(payment.getStatus()).isEqualTo(PaymentTransactionStatus.SUCCEEDED);
        assertThat(payment.getSucceededAt()).isNotNull();
        verify(transactionRepository).save(payment);
        verify(orderRepository).save(order);
    }

    @Test
    void expiredOrderCannotBeSettled() {
        BillingOrder order = payableOrder(LocalDateTime.now(ZoneOffset.UTC).minusSeconds(1));
        when(orderRepository.findByIdForUpdate("order-1")).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> service.settleMockPayment("tenant-1", "order-1"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("ORDER_EXPIRED");
        assertThat(order.getStatus()).isEqualTo(BillingOrderStatus.EXPIRED);
        verify(orderRepository).save(order);
    }

    private BillingOrder payableOrder(LocalDateTime expiresAt) {
        return BillingOrder.builder()
                .id("order-1")
                .tenant(Tenant.builder().id("tenant-1").build())
                .status(BillingOrderStatus.PENDING_PAYMENT)
                .expiresAt(expiresAt)
                .build();
    }
}
