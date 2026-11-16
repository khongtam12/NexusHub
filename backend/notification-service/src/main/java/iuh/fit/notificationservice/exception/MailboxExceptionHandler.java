package iuh.fit.notificationservice.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestControllerAdvice
public class MailboxExceptionHandler {

    @ExceptionHandler(MailboxAlreadyConnectedException.class)
    public ResponseEntity<Map<String, Object>> handleConflict(
            MailboxAlreadyConnectedException ex
    ) {
        String traceId = UUID.randomUUID().toString();
        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(Map.of(
                        "code", "MAILBOX_ALREADY_CONNECTED",
                        "message", ex.getMessage(),
                        "traceId", traceId
                ));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleBadRequest(
            IllegalArgumentException ex
    ) {
        String traceId = UUID.randomUUID().toString();
        log.warn("Mailbox request rejected traceId={} reason={}", traceId, ex.getMessage());
        return ResponseEntity
                .badRequest()
                .body(Map.of(
                        "code", "MAILBOX_CONFIGURATION_INVALID",
                        "message", "The mailbox settings are invalid or the server could not be reached.",
                        "traceId", traceId
                ));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleUnexpected(Exception ex) {
        String traceId = UUID.randomUUID().toString();
        log.error("Unhandled exception in notification-service traceId={}", traceId, ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                "code", "INTERNAL_ERROR",
                "message", "An unexpected error occurred. Please try again.",
                "traceId", traceId));
    }
}
