package iuh.fit.workspaceservice.model.billing;

public enum BillingOrderStatus {
    PENDING_PAYMENT,
    PROCESSING,
    PAID,
    PAYMENT_FAILED,
    NEEDS_REVIEW,
    EXPIRED,
    CANCELED,
    REFUNDED
}
