package iuh.fit.notificationservice.exception;

public class MailboxAlreadyConnectedException extends RuntimeException {

    public MailboxAlreadyConnectedException(String message) {
        super(message);
    }
}
