package iuh.fit.notificationservice.exception;

public class GmailApiException extends RuntimeException {

    private final int statusCode;

    public GmailApiException(String message, int statusCode, Throwable cause) {
        super(message, cause);
        this.statusCode = statusCode;
    }

    public int getStatusCode() {
        return statusCode;
    }
}
