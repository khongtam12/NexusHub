package iuh.fit.workspaceservice.model.billing;

public enum BillingOrderType {
    TRIAL_CONVERSION,
    NEW_SUBSCRIPTION,
    UPGRADE,
    DOWNGRADE,
    RENEWAL,
    CHANGE_BILLING_CYCLE,
    REACTIVATION,
    PAYMENT_RECOVERY,
    SUBSCRIPTION_RESUMED
}
