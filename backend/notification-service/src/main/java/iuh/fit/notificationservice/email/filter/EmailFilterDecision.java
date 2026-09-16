package iuh.fit.notificationservice.email.filter;

public enum  EmailFilterDecision {
    PROCESS,
    IGNORE_SOCIAL,
    IGNORE_NEWSLETTER,
    IGNORE_AUTOMATED,
    IGNORE_BOUNCE,
    IGNORE_SPAM,
    IGNORE_BLOCKED_SENDER
}
