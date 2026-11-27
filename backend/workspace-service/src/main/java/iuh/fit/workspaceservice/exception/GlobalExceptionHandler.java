package iuh.fit.workspaceservice.exception;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Set<String> SAFE_PROVIDER_CODES = Set.of(
            "APIPAY_NOT_CONFIGURED", "APIPAY_UNSUPPORTED_CURRENCY", "APIPAY_CHECKOUT_FAILED",
            "APIPAY_INVALID_RESPONSE", "PAYMENT_PROVIDER_UNAVAILABLE");
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> handleExpected(ResponseStatusException ex) {
        String traceId = UUID.randomUUID().toString();
        String code = publicCode(ex.getReason(), "REQUEST_REJECTED");
        String message = publicMessage(ex.getReason(), "The request could not be completed.");
        if (ex.getStatusCode().is5xxServerError() || looksTechnical(message)) {
            log.error("Suppressed workspace-service error traceId={}", traceId, ex);
            if (SAFE_PROVIDER_CODES.contains(code)) {
                message = "The payment service is temporarily unavailable. Please try again or contact support.";
            } else {
                code = "INTERNAL_ERROR";
                message = "An unexpected error occurred. Please try again.";
            }
        }
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of(
                "code", code, "message", message, "traceId", traceId));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, String>> handleUnexpected(Exception ex) {
        String traceId = UUID.randomUUID().toString();
        log.error("Unhandled exception in workspace-service traceId={}", traceId, ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                "code", "INTERNAL_ERROR", "message", "An unexpected error occurred. Please try again.", "traceId", traceId));
    }

    private String publicCode(String reason, String fallback) {
        if (reason == null) return fallback;
        int separator = reason.indexOf(':');
        String candidate = separator > 0 ? reason.substring(0, separator).trim() : reason.trim();
        return candidate.matches("[A-Z][A-Z0-9_]{2,}") ? candidate : fallback;
    }

    private String publicMessage(String reason, String fallback) {
        if (reason == null || reason.isBlank()) return fallback;
        int separator = reason.indexOf(':');
        return separator > 0 && separator + 1 < reason.length() ? reason.substring(separator + 1).trim() : reason;
    }

    private boolean looksTechnical(String message) {
        String lower = message.toLowerCase();
        return lower.contains("sqlstate") || lower.contains("psqlexception") || lower.contains("hibernate")
                || lower.contains("jdbc") || lower.contains("duplicate key") || lower.contains("constraint ")
                || lower.contains("caused by:") || lower.contains("java.lang.");
    }
}
