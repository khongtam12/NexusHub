package iuh.fit.workspaceservice.service.billing.payment;

public record CheckoutResult(
        String providerCheckoutId,
        String providerTransactionId,
        String checkoutUrl,
        String qrUrl,
        String paymentContent,
        String bankPublicId,
        boolean sandbox) {
}
