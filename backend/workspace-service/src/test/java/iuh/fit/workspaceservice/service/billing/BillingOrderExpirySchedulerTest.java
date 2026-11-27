package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.model.billing.BillingOrder;
import iuh.fit.workspaceservice.model.billing.BillingOrderStatus;
import iuh.fit.workspaceservice.model.billing.PaymentTransaction;
import iuh.fit.workspaceservice.model.billing.PaymentTransactionStatus;
import iuh.fit.workspaceservice.repository.billing.BillingOrderRepository;
import iuh.fit.workspaceservice.repository.billing.PaymentTransactionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BillingOrderExpirySchedulerTest {
    @Mock BillingOrderRepository orderRepository;
    @Mock PaymentTransactionRepository transactionRepository;
    @InjectMocks BillingOrderExpiryScheduler scheduler;

    @Test
    void expiresPendingOrderAndItsLatestPaymentAttempt() {
        BillingOrder order = BillingOrder.builder()
                .id("order-1")
                .status(BillingOrderStatus.PENDING_PAYMENT)
                .build();
        PaymentTransaction payment = PaymentTransaction.builder()
                .id("payment-1")
                .status(PaymentTransactionStatus.PENDING)
                .build();
        when(orderRepository.findTop100ByStatusAndExpiresAtBeforeOrderByExpiresAtAsc(
                eq(BillingOrderStatus.PENDING_PAYMENT), any())).thenReturn(List.of(order));
        when(transactionRepository.findFirstByBillingOrderIdOrderByAttemptNumberDesc("order-1"))
                .thenReturn(Optional.of(payment));

        scheduler.expirePendingOrders();

        assertThat(order.getStatus()).isEqualTo(BillingOrderStatus.EXPIRED);
        assertThat(payment.getStatus()).isEqualTo(PaymentTransactionStatus.EXPIRED);
        verify(transactionRepository).save(payment);
        verify(orderRepository).saveAll(List.of(order));
    }
}
