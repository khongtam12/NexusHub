package iuh.fit.channelservice.exception;

/**
 * Lỗi do chính Telegram Bot API trả về ({"ok": false, ...}) hoặc do không gọi
 * được tới Telegram. Giữ lại description gốc để hiển thị đúng nguyên nhân cho
 * người dùng (token sai, webhook URL không phải HTTPS, bot bị chặn...).
 */
public class TelegramApiException extends ChannelApiException {

    public TelegramApiException(String message, Integer errorCode) {
        this(message, errorCode, null);
    }

    public TelegramApiException(String message, Integer errorCode, Integer retryAfterSeconds) {
        super(message, errorCode, retryAfterSeconds);
    }

    public TelegramApiException(String message, Throwable cause) {
        super(message, cause);
    }
}
