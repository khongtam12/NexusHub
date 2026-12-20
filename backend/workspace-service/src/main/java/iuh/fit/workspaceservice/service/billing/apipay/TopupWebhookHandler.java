package iuh.fit.workspaceservice.service.billing.apipay;

import iuh.fit.workspaceservice.model.billing.*;
import iuh.fit.workspaceservice.repository.billing.AiCreditTopupOrderRepository;
import iuh.fit.workspaceservice.repository.billing.AiCreditTopupPaymentTransactionRepository;
import iuh.fit.workspaceservice.service.billing.AiCreditTopupService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class TopupWebhookHandler {

    private static final Pattern TOPUP_ORDER_NUMBER_PATTERN = Pattern
            .compile("(?i)(?<![A-Z0-9])TOP-?(\\d{8})-?([A-Z0-9]{8,12})(?![A-Z0-9])");

    private final AiCreditTopupOrderRepository orderRepository;
    private final AiCreditTopupPaymentTransactionRepository transactionRepository;
    private final AiCreditTopupService topupService;

    public static String extractTopupOrderNumber(String content) {
        if (content == null || content.isBlank()) {
            return null;
        }
        Matcher matcher = TOPUP_ORDER_NUMBER_PATTERN.matcher(content);
        if (matcher.find()) {
            return ("TOP-" + matcher.group(1) + "-" + matcher.group(2)).toUpperCase(Locale.ROOT);
        }
        return null;
    }

    public HandleResult handleTopupPayment(
            String topupOrderNumber,
            String providerEventId,
            String providerTransactionId,
            long amountVnd,
            String receivedBankPublicId,
            boolean sandbox,
            String rawPayload) {
        AiCreditTopupOrder order = orderRepository.findByOrderNumberForUpdate(topupOrderNumber).orElse(null);
        if (order == null) {
            return HandleResult.rejected("No top-up order matches the payment content");
        }
        if (order.getPaymentProvider() != PaymentProviderType.APIPAY) {
            return HandleResult.rejected("Top-up order does not use APIpay");
        }
        if (order.isProviderSandbox() != sandbox) {
            return HandleResult.rejected("Webhook environment does not match top-up checkout environment");
        }
        if (order.getBankPublicId() == null
                || (!sandbox && receivedBankPublicId == null)
                || (receivedBankPublicId != null && !order.getBankPublicId().equals(receivedBankPublicId))) {
            return HandleResult.rejected("Receiving bank account does not match top-up order");
        }

        AiCreditTopupPaymentTransaction existingTx = transactionRepository
                .findByProviderAndProviderTransactionId(PaymentProviderType.APIPAY, providerTransactionId)
                .orElse(null);
        if (existingTx != null && !existingTx.getTopupOrderId().equals(order.getId())) {
            return HandleResult.rejected("Provider transaction was already used by another top-up order");
        }

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);

        // Duplicate payment on an already PAID order: keep PAID, log DUPLICATE_PAYMENT,
        // grant 0 credits.
        if (order.getStatus() == TopupOrderStatus.PAID) {
            if (existingTx == null) {
                recordTransaction(order, providerTransactionId, providerEventId, amountVnd,
                        TopupPaymentTransactionStatus.DUPLICATE_PAYMENT, rawPayload, now);
                order.setReviewReason("Duplicate payment received for already paid order: tx=" + providerTransactionId);
                orderRepository.save(order);
            }
            return HandleResult.processed("Duplicate payment recorded for manual review");
        }

        // Amount mismatch: mark MANUAL_REVIEW, grant 0 credits.
        if (amountVnd != order.getAmountVnd()) {
            recordTransaction(order, providerTransactionId, providerEventId, amountVnd,
                    TopupPaymentTransactionStatus.AMOUNT_MISMATCH, rawPayload, now);
            order.setStatus(TopupOrderStatus.MANUAL_REVIEW);
            order.setReviewReason("Amount mismatch: expected=" + order.getAmountVnd() + ", received=" + amountVnd);
            orderRepository.save(order);
            return HandleResult.rejected("Paid amount does not match top-up order total");
        }

        // Late payment (order expired/canceled or payment/period deadline passed): mark
        // MANUAL_REVIEW, grant 0 credits.
        boolean expiredOrClosed = order.getStatus() == TopupOrderStatus.EXPIRED
                || order.getStatus() == TopupOrderStatus.CANCELED
                || order.getStatus() == TopupOrderStatus.MANUAL_REVIEW
                || !order.getPaymentExpiresAt().isAfter(now)
                || !order.getGrantExpiresAtSnapshot().isAfter(now);
        if (expiredOrClosed) {
            recordTransaction(order, providerTransactionId, providerEventId, amountVnd,
                    TopupPaymentTransactionStatus.LATE_PAYMENT, rawPayload, now);
            order.setStatus(TopupOrderStatus.MANUAL_REVIEW);
            order.setReviewReason("Late payment arrived after order or billing period expiration");
            orderRepository.save(order);
            return HandleResult.processed("Late top-up payment moved to manual review");
        }

        // Valid PENDING order -> settle PAID + create single grant + evict cache
        // afterCommit.
        topupService.settlePaidOrder(
                order,
                PaymentProviderType.APIPAY,
                providerTransactionId,
                providerEventId,
                amountVnd,
                rawPayload,
                now);
        return HandleResult.processed(null);
    }

    private void recordTransaction(
            AiCreditTopupOrder order,
            String providerTransactionId,
            String providerEventId,
            long amountVnd,
            TopupPaymentTransactionStatus status,
            String rawPayload,
            LocalDateTime now) {
        transactionRepository.save(AiCreditTopupPaymentTransaction.builder()
                .id(UUID.randomUUID().toString())
                .topupOrderId(order.getId())
                .tenantId(order.getTenantId())
                .provider(PaymentProviderType.APIPAY)
                .providerTransactionId(providerTransactionId)
                .providerEventId(providerEventId)
                .amountVnd(amountVnd)
                .currency(order.getCurrency())
                .status(status)
                .rawPayload(rawPayload)
                .receivedAt(now)
                .build());
    }

    public record HandleResult(PaymentWebhookStatus webhookStatus, String message) {
        static HandleResult processed(String message) {
            return new HandleResult(PaymentWebhookStatus.PROCESSED, message);
        }

        static HandleResult rejected(String message) {
            return new HandleResult(PaymentWebhookStatus.REJECTED, message);
        }
    }
}
