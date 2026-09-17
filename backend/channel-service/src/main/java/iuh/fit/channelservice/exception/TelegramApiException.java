package iuh.fit.channelservice.exception;

import lombok.Getter;

/**
 * Lỗi do chính Telegram Bot API trả về ({"ok": false, ...}) hoặc do không gọi
 * được tới Telegram. Giữ lại description gốc để hiển thị đúng nguyên nhân cho
 * người dùng (token sai, webhook URL không phải HTTPS, bot bị chặn...).
 */
@Getter
public class TelegramApiException extends RuntimeException {

    private final Integer errorCode;

    private final Integer retryAfterSeconds;

    public TelegramApiException(String message, Integer errorCode) {
        this(message, errorCode, null);
    }

    public TelegramApiException(String message, Integer errorCode, Integer retryAfterSeconds) {
        super(message);
        this.errorCode = errorCode;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public TelegramApiException(String message, Throwable cause) {
        super(message, cause);
        this.errorCode = null;
        this.retryAfterSeconds = null;
    }
}
