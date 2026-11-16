package iuh.fit.workspaceservice.service.billing.payment;

public record CheckoutCommand(
        String orderId,
        String orderNumber,
        long amountMinor,
        String currency,
        int attemptNumber) {
}
