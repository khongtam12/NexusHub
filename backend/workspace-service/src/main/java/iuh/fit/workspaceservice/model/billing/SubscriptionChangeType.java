package iuh.fit.workspaceservice.model.billing;

public enum SubscriptionChangeType {
    TRIAL_CONVERSION,
    REACTIVATION,
    UPGRADE,
    DOWNGRADE,
    CHANGE_BILLING_CYCLE,
    RENEW_EARLY,
    PAYMENT_RECOVERY,
    SUBSCRIPTION_RESUMED
}
