package iuh.fit.channelservice.outbound;

import iuh.fit.channelservice.exception.TelegramApiException;

import java.util.Locale;

public enum CampaignFailureCode {
    BOT_BLOCKED,
    RECIPIENT_UNAVAILABLE,
    NO_CHANNEL_IDENTITY,
    MULTIPLE_CHANNEL_IDENTITIES,
    CHANNEL_UNAVAILABLE,
    DELIVERY_FAILED;

    public static CampaignFailureCode of(Throwable failure) {
        for (Throwable current = failure; current != null; current = next(current)) {
            if (current instanceof TelegramApiException telegram) {
                return ofTelegram(telegram.getErrorCode(), telegram.getMessage());
            }
        }
        return DELIVERY_FAILED;
    }

    private static CampaignFailureCode ofTelegram(Integer errorCode, String message) {
        if (errorCode == null) {
            return DELIVERY_FAILED;
        }
        String text = message == null ? "" : message.toLowerCase(Locale.ROOT);
        if (errorCode == 401) {
            return CHANNEL_UNAVAILABLE;
        }
        if (errorCode == 403 && text.contains("bot was blocked by the user")) {
            return BOT_BLOCKED;
        }
        if ((errorCode == 400 || errorCode == 403)
                && (text.contains("user is deactivated")
                || text.contains("chat not found")
                || text.contains("bot can't initiate conversation"))) {
            return RECIPIENT_UNAVAILABLE;
        }
        return DELIVERY_FAILED;
    }

    private static Throwable next(Throwable current) {
        Throwable cause = current.getCause();
        return cause == current ? null : cause;
    }
}
