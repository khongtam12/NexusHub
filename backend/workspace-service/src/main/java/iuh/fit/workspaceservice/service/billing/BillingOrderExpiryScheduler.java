package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.model.billing.BillingOrder;
import iuh.fit.workspaceservice.model.billing.BillingOrderStatus;
import iuh.fit.workspaceservice.model.billing.PaymentTransactionStatus;
import iuh.fit.workspaceservice.repository.billing.BillingOrderRepository;
import iuh.fit.workspaceservice.repository.billing.PaymentTransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class BillingOrderExpiryScheduler {
    private final BillingOrderRepository orderRepository;
    private final PaymentTransactionRepository transactionRepository;

    @Scheduled(fixedDelayString = "${billing.order.expiry-processor.fixed-delay-ms:60000}")
    @Transactional
    public void expirePendingOrders() {
        List<BillingOrder> expired = orderRepository
                .findTop100ByStatusAndExpiresAtBeforeOrderByExpiresAtAsc(
                        BillingOrderStatus.PENDING_PAYMENT, LocalDateTime.now(ZoneOffset.UTC));
        for (BillingOrder order : expired) {
            order.setStatus(BillingOrderStatus.EXPIRED);
            transactionRepository.findFirstByBillingOrderIdOrderByAttemptNumberDesc(order.getId())
                    .filter(payment -> payment.getStatus() == PaymentTransactionStatus.CREATED
                            || payment.getStatus() == PaymentTransactionStatus.PENDING)
                    .ifPresent(payment -> {
                        payment.setStatus(PaymentTransactionStatus.EXPIRED);
                        transactionRepository.save(payment);
                    });
        }
        if (!expired.isEmpty()) {
            orderRepository.saveAll(expired);
            log.info("Expired {} unpaid billing order(s)", expired.size());
        }
    }
}
