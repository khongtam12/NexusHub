package iuh.fit.conversationservice.outbound.model;

import java.util.Arrays;

public enum RecipientFailureReason {
    BOT_BLOCKED,
    RECIPIENT_UNAVAILABLE,
    NO_CHANNEL_IDENTITY,
    MULTIPLE_CHANNEL_IDENTITIES,
    CHANNEL_UNAVAILABLE,
    EMPTY_CONTENT,
    DELIVERY_FAILED;

    public static RecipientFailureReason fromCode(String code) {
        if (code == null || code.isBlank()) {
            return DELIVERY_FAILED;
        }
        return Arrays.stream(values())
                .filter(reason -> reason.name().equalsIgnoreCase(code.trim()))
                .findFirst()
                .orElse(DELIVERY_FAILED);
    }
}
