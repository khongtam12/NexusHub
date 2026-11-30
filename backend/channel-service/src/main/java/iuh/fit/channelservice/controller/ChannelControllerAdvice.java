package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.exception.ChannelNotFoundException;
import iuh.fit.channelservice.exception.EmailChannelConflictException;
import iuh.fit.channelservice.exception.ChannelApiException;
import iuh.fit.channelservice.exception.PlanEntitlementException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;
import java.util.UUID;

@RestControllerAdvice
@Slf4j
public class ChannelControllerAdvice {

    @ExceptionHandler(ChannelNotFoundException.class)
    public ResponseEntity<Map<String, String>> notFound(ChannelNotFoundException ex) {
        return error(HttpStatus.NOT_FOUND, "CHANNEL_NOT_FOUND", ex.getMessage());
    }

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    public ResponseEntity<Map<String, String>> badRequest(RuntimeException ex) {
        return error(HttpStatus.BAD_REQUEST, "INVALID_CHANNEL_REQUEST", safeMessage(ex.getMessage()));
    }

    /** Nền tảng kênh ngoài từ chối (Telegram: token sai...): trả nguyên lý do cho người dùng. */
    @ExceptionHandler(ChannelApiException.class)
    public ResponseEntity<Map<String, String>> channelApiRejected(ChannelApiException ex) {
        return error(HttpStatus.BAD_REQUEST, "CHANNEL_PROVIDER_REJECTED", safeMessage(ex.getMessage()));
    }

    @ExceptionHandler(EmailChannelConflictException.class)
    public ResponseEntity<Map<String, String>> emailChannelConflict(EmailChannelConflictException ex) {
        return error(HttpStatus.CONFLICT, "EMAIL_CHANNEL_CONFLICT", ex.getMessage());
    }

    @ExceptionHandler(PlanEntitlementException.class)
    public ResponseEntity<Map<String, String>> planEntitlement(PlanEntitlementException ex) {
        return error(ex.getStatus(), "PLAN_UPGRADE_REQUIRED", ex.getMessage());
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<Map<String, String>> conflict(ObjectOptimisticLockingFailureException ex) {
        return error(HttpStatus.CONFLICT, "CHANNEL_STATE_OUTDATED",
                "The channel was changed elsewhere. Refresh and try again.");
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<Map<String, String>> missingHeader(MissingRequestHeaderException ex) {
        return error(HttpStatus.BAD_REQUEST, "REQUIRED_HEADER_MISSING", "A required request header is missing.");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, String>> unreadable(HttpMessageNotReadableException ex) {
        return error(HttpStatus.BAD_REQUEST, "INVALID_REQUEST_BODY", "The request body could not be read.");
    }

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, String>> tooLarge(org.springframework.web.multipart.MaxUploadSizeExceededException ex) {
        return error(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "The file is larger than the allowed size.");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<?> unexpected(Exception ex) {
        if (ex instanceof ErrorResponse errorResponse && errorResponse.getStatusCode().is4xxClientError()) {
            return error(errorResponse.getStatusCode(), "REQUEST_REJECTED", "The request could not be processed.");
        }
        String traceId = UUID.randomUUID().toString();
        log.error("Unhandled exception in channel-service traceId={}", traceId, ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                "code", "INTERNAL_ERROR",
                "message", "An unexpected error occurred. Please try again.",
                "traceId", traceId));
    }

    private ResponseEntity<Map<String, String>> error(HttpStatusCode status, String code, String message) {
        String traceId = UUID.randomUUID().toString();
        return ResponseEntity.status(status).body(Map.of(
                "code", code,
                "message", message == null || message.isBlank() ? "The request could not be completed." : message,
                "traceId", traceId));
    }

    private String safeMessage(String message) {
        if (message == null || message.isBlank()) {
            return "The request could not be completed.";
        }
        String lower = message.toLowerCase();
        if (lower.contains("sqlstate") || lower.contains("psqlexception") || lower.contains("hibernate")
                || lower.contains("jdbc") || lower.contains("duplicate key") || lower.contains("constraint ")
                || lower.contains("caused by:") || lower.contains("java.lang.")) {
            return "The request could not be completed.";
        }
        return message;
    }
}
