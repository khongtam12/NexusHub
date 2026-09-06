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

    public TelegramApiException(String message, Integer errorCode) {
        super(message);
        this.errorCode = errorCode;
    }

    public TelegramApiException(String message, Throwable cause) {
        super(message, cause);
        this.errorCode = null;
    }
}
