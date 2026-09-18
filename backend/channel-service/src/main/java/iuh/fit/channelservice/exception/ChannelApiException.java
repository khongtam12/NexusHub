package iuh.fit.channelservice.exception;

import lombok.Getter;

/**
 * Lỗi khi gọi API của nền tảng kênh ngoài. {@link iuh.fit.channelservice.util.FailureClassifier}
 * dựa vào {@code errorCode} (theo ngữ nghĩa HTTP) để quyết định có thử lại hay không.
 */
@Getter
public class ChannelApiException extends RuntimeException {

    private final Integer errorCode;

    private final Integer retryAfterSeconds;

    public ChannelApiException(String message, Integer errorCode, Integer retryAfterSeconds) {
        super(message);
        this.errorCode = errorCode;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public ChannelApiException(String message, Throwable cause) {
        super(message, cause);
        this.errorCode = null;
        this.retryAfterSeconds = null;
    }
}
