package iuh.fit.channelservice.exception;

import lombok.Getter;

@Getter
public class InstagramApiException extends RuntimeException {

    private final Integer httpStatus;
    private final Integer errorCode;
    private final Integer errorSubcode;

    public InstagramApiException(String message, Integer httpStatus) {
        this(message, httpStatus, null, null, null);
    }

    public InstagramApiException(String message, Throwable cause) {
        this(message, null, null, null, cause);
    }

    public InstagramApiException(String message, Integer httpStatus, Integer errorCode, Integer errorSubcode) {
        this(message, httpStatus, errorCode, errorSubcode, null);
    }

    public InstagramApiException(String message, Integer httpStatus, Integer errorCode, Integer errorSubcode, Throwable cause) {
        super(message, cause);
        this.httpStatus = httpStatus;
        this.errorCode = errorCode;
        this.errorSubcode = errorSubcode;
    }

    public boolean isOutsideMessagingWindow() {
        return (errorCode != null && errorCode == 10)
                || (errorSubcode != null && errorSubcode == 2534022);
    }

    public boolean isTokenExpiredOrInvalid() {
        return (errorCode != null && errorCode == 190)
                || (httpStatus != null && httpStatus == 401);
    }
}

