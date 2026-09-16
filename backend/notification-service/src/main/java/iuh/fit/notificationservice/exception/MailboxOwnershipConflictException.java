package iuh.fit.notificationservice.exception;

public class MailboxOwnershipConflictException extends RuntimeException {
    public MailboxOwnershipConflictException(String message) {
        super(message);
    }
}
