package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.model.billing.*;
import iuh.fit.workspaceservice.repository.billing.BillingOrderRepository;
import iuh.fit.workspaceservice.repository.billing.PaymentTransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class BillingPaymentSettlementService {
    private final BillingOrderRepository orderRepository;
    private final PaymentTransactionRepository transactionRepository;

    @Transactional
    public BillingOrder settleMockPayment(String tenantId, String orderId) {
        BillingOrder order = orderRepository.findByIdForUpdate(orderId)
                .filter(candidate -> candidate.getTenant().getId().equals(tenantId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND"));
        if (order.getStatus() == BillingOrderStatus.PAID) return order;
        if (order.getStatus() == BillingOrderStatus.CANCELED || order.getStatus() == BillingOrderStatus.REFUNDED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "ORDER_NOT_PAYABLE");
        }

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (order.getExpiresAt().isBefore(now)) {
            order.setStatus(BillingOrderStatus.EXPIRED);
            orderRepository.save(order);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "ORDER_EXPIRED");
        }
        PaymentTransaction payment = transactionRepository
                .findFirstByBillingOrderIdOrderByAttemptNumberDesc(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "PAYMENT_ATTEMPT_NOT_FOUND"));
        payment.setStatus(PaymentTransactionStatus.SUCCEEDED);
        payment.setProviderTransactionId(payment.getProviderTransactionId() != null
                ? payment.getProviderTransactionId()
                : "mock_tx_" + UUID.randomUUID());
        payment.setSucceededAt(now);
        transactionRepository.save(payment);

        order.setStatus(BillingOrderStatus.PAID);
        order.setPaidAt(now);
        order.setFulfillmentError(null);
        order.setPublicErrorCode(null);
        order.setInternalDiagnostic(null);
        return orderRepository.save(order);
    }

    @Transactional
    public void recordFulfillment(String orderId, String publicErrorCode, String publicMessage,
            String internalDiagnostic) {
        BillingOrder order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND"));
        if (publicErrorCode == null) {
            order.setFulfilledAt(LocalDateTime.now(ZoneOffset.UTC));
            order.setFulfillmentError(null);
            order.setPublicErrorCode(null);
            order.setInternalDiagnostic(null);
        } else {
            order.setPublicErrorCode(limit(publicErrorCode, 64));
            order.setFulfillmentError(limit(publicMessage, 1000));
            order.setInternalDiagnostic(limit(internalDiagnostic, 8000));
        }
        orderRepository.save(order);
    }

    private String limit(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) return value;
        return value.substring(0, maxLength);
    }
}
