package iuh.fit.taxonomyservice.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.UUID;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> handleExpected(ResponseStatusException ex) {
        String traceId = UUID.randomUUID().toString();
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of(
                "code", "REQUEST_REJECTED",
                "message", ex.getReason() == null ? "The request could not be completed." : ex.getReason(),
                "traceId", traceId));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, String>> handleUnexpected(Exception ex) {
        String traceId = UUID.randomUUID().toString();
        log.error("Unhandled exception in taxonomy-service traceId={}", traceId, ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                "code", "INTERNAL_ERROR", "message", "An unexpected error occurred. Please try again.", "traceId", traceId));
    }
}
