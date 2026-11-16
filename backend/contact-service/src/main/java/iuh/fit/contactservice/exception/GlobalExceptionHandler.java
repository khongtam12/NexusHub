package iuh.fit.contactservice.exception;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.UUID;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> handleExpected(ResponseStatusException ex) {
        String traceId = UUID.randomUUID().toString();
        String reason = ex.getReason();
        String message = safeExpectedMessage(reason);
        String code = "REQUEST_REJECTED";
        if (reason != null && reason.startsWith("PLAN_UPGRADE_REQUIRED:")) {
            code = "PLAN_UPGRADE_REQUIRED";
        } else if (reason != null && reason.startsWith("PLAN_ENTITLEMENTS_UNAVAILABLE:")) {
            code = "PLAN_ENTITLEMENTS_UNAVAILABLE";
            message = "Plan access could not be checked. Please try again.";
        } else if (ex.getStatusCode().is5xxServerError()) {
            code = "INTERNAL_ERROR";
            message = "An unexpected error occurred. Please try again.";
        }
        if (!message.equals(reason)) {
            log.warn("Suppressed technical contact-service error traceId={} reason={}", traceId, ex.getReason());
        }
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of(
                "code", code,
                "message", message,
                "traceId", traceId));
    }

    private String safeExpectedMessage(String reason) {
        if (reason == null || reason.isBlank()) {
            return "The request could not be completed.";
        }
        String lower = reason.toLowerCase();
        if (lower.contains("sqlstate") || lower.contains("psqlexception")
                || lower.contains("hibernate") || lower.contains("jdbc")
                || lower.contains("duplicate key") || lower.contains("constraint ")
                || lower.contains("caused by:") || lower.contains("java.lang.")) {
            return "The request could not be completed.";
        }
        return reason;
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, String>> handleUnexpected(Exception ex) {
        String traceId = UUID.randomUUID().toString();
        log.error("Unhandled exception in contact-service traceId={}", traceId, ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                "code", "INTERNAL_ERROR", "message", "An unexpected error occurred. Please try again.", "traceId", traceId));
    }
}
