package iuh.fit.knowledgeservice.exception;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> handleResponseStatusException(
            ResponseStatusException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.valueOf(ex.getStatusCode().value());
        String traceId = UUID.randomUUID().toString();
        String reason = ex.getReason();
        String code = "REQUEST_REJECTED";
        String message = reason == null || reason.isBlank() ? "The request could not be completed." : reason;
        int separator = message.indexOf(':');
        if (separator > 0) {
            String candidate = message.substring(0, separator).trim();
            if (candidate.matches("[A-Z][A-Z0-9_]+")) {
                code = candidate;
                message = message.substring(separator + 1).trim();
            }
        }
        if (status.is5xxServerError() || looksTechnical(message)) {
            log.error("Suppressed knowledge-service error traceId={} path={} reason={}",
                    traceId, request.getRequestURI(), reason);
            code = "INTERNAL_ERROR";
            message = "An unexpected error occurred. Please try again.";
        }
        return ResponseEntity.status(status).body(Map.of(
                "code", code,
                "message", message,
                "traceId", traceId));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleUnexpectedException(
            Exception ex, HttpServletRequest request) {
        String traceId = UUID.randomUUID().toString();
        log.error("Unhandled exception in knowledge-service traceId={} path={}",
                traceId, request.getRequestURI(), ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                "code", "INTERNAL_ERROR",
                "message", "An unexpected error occurred. Please try again.",
                "traceId", traceId));
    }

    private boolean looksTechnical(String message) {
        String lower = message.toLowerCase();
        return lower.contains("sqlstate") || lower.contains("psqlexception") || lower.contains("hibernate")
                || lower.contains("jdbc") || lower.contains("duplicate key") || lower.contains("constraint ")
                || lower.contains("caused by:") || lower.contains("java.lang.");
    }
}
