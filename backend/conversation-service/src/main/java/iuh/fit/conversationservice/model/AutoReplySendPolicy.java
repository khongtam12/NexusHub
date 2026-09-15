package iuh.fit.conversationservice.model;

public enum AutoReplySendPolicy {
    ONCE_PER_CONVERSATION,
    ONCE_PER_CUSTOMER_PER_DAY,
    COOLDOWN,
    EVERY_INBOUND
}
