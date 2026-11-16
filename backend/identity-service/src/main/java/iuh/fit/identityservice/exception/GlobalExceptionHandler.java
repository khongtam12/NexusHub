package iuh.fit.identityservice.exception;

import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.util.Objects;
import java.util.Map;
import java.util.UUID;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> handlingResponseStatus(ResponseStatusException exception) {
        String traceId = UUID.randomUUID().toString();
        if (exception.getStatusCode().is5xxServerError()) {
            log.error("Identity request failed traceId={}", traceId, exception);
            return ResponseEntity.status(exception.getStatusCode()).body(Map.of(
                    "code", "INTERNAL_ERROR", "message", "An unexpected error occurred. Please try again.",
                    "traceId", traceId));
        }
        return ResponseEntity.status(exception.getStatusCode()).body(Map.of(
                "code", "REQUEST_REJECTED", "message", "The request could not be completed.",
                "traceId", traceId));
    }

    @ExceptionHandler(value = Exception.class)
    ResponseEntity<Map<String, String>> handlingRuntimeException(Exception exception) {
        String traceId = UUID.randomUUID().toString();
        log.error("Unhandled exception in identity-service traceId={}", traceId, exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                "code", "INTERNAL_ERROR",
                "message", "An unexpected error occurred. Please try again.",
                "traceId", traceId));
    }

    @ExceptionHandler(value = AppException.class)
    ResponseEntity<Map<String, String>> handlingAppException(AppException exception) {
        ErrorCode errorCode = exception.getErrorCode();
        String traceId = UUID.randomUUID().toString();
        return ResponseEntity.badRequest().body(Map.of(
                "code", errorCode.name(),
                "message", errorCode.getMessage(),
                "traceId", traceId));
    }

    @ExceptionHandler(value = MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, String>> handlingValidation(MethodArgumentNotValidException exception) {
        String enumKey = Objects.requireNonNull(exception.getFieldError()).getDefaultMessage();
        ErrorCode errorCode = ErrorCode.INVALID_KEY;
        try {
            errorCode = ErrorCode.valueOf(enumKey);
        } catch (IllegalArgumentException e) {
            // keep default
        }

        String traceId = UUID.randomUUID().toString();
        return ResponseEntity.badRequest().body(Map.of(
                "code", errorCode.name(),
                "message", errorCode.getMessage(),
                "traceId", traceId));
    }
}
