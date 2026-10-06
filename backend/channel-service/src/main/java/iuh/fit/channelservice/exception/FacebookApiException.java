package iuh.fit.channelservice.exception;

public class FacebookApiException extends ChannelApiException {

    public FacebookApiException(String message, Integer errorCode) {
        this(message, errorCode, null);
    }

    public FacebookApiException(String message, Integer errorCode, Integer retryAfterSeconds) {
        super(message, errorCode, retryAfterSeconds);
    }

    public FacebookApiException(String message, Throwable cause) {
        super(message, cause);
    }
}
