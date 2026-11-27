package iuh.fit.conversationservice.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Objects;
import java.util.Map;
import java.util.UUID;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    ResponseEntity<Map<String, String>> handlingResponseStatus(org.springframework.web.server.ResponseStatusException exception) {
        boolean notFound = exception.getStatusCode().value() == 404;
        return ResponseEntity.status(exception.getStatusCode()).body(Map.of(
                "code", notFound ? "CONVERSATION_NOT_EXISTED" : "ACCESS_DENIED",
                "message", notFound ? "Conversation is unavailable." : "Access denied.",
                "traceId", UUID.randomUUID().toString()));
    }

    @ExceptionHandler(value = Exception.class)
    ResponseEntity<Map<String, String>> handlingException(Exception exception) {
        String traceId = UUID.randomUUID().toString();
        log.error("Unhandled exception in conversation-service traceId={}", traceId, exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                "code", "INTERNAL_ERROR",
                "message", "An unexpected error occurred. Please try again.",
                "traceId", traceId));
    }

    @ExceptionHandler(value = ServletRequestBindingException.class)
    ResponseEntity<Map<String, String>> handlingRequestBindingException(ServletRequestBindingException exception) {
        String traceId = UUID.randomUUID().toString();
        log.warn("Missing or invalid request binding traceId={} reason={}", traceId, exception.getMessage());
        return ResponseEntity.badRequest().body(Map.of(
                "code", ErrorCode.INVALID_KEY.name(),
                "message", ErrorCode.INVALID_KEY.getMessage(),
                "traceId", traceId));
    }

    @ExceptionHandler(value = IllegalArgumentException.class)
    ResponseEntity<Map<String, String>> handlingIllegalArgumentException(IllegalArgumentException exception) {
        String traceId = UUID.randomUUID().toString();
        log.warn("Conversation request rejected traceId={} reason={}", traceId, exception.getMessage());
        return ResponseEntity.badRequest().body(Map.of(
                "code", ErrorCode.INVALID_KEY.name(),
                "message", ErrorCode.INVALID_KEY.getMessage(),
                "traceId", traceId));
    }

    @ExceptionHandler(value = AppException.class)
    ResponseEntity<Map<String, String>> handlingAppException(AppException exception) {
        ErrorCode errorCode = exception.getErrorCode();
        String message = exception.getMessage() != null && !exception.getMessage().isBlank()
                ? exception.getMessage()
                : errorCode.getMessage();
        String traceId = UUID.randomUUID().toString();
        return ResponseEntity.status(errorCode.getHttpStatus()).body(Map.of(
                "code", errorCode.name(),
                "message", message,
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

    @ExceptionHandler(value = ObjectOptimisticLockingFailureException.class)
    ResponseEntity<Map<String, String>> handlingOptimisticLockingFailure(ObjectOptimisticLockingFailureException exception) {
        String traceId = UUID.randomUUID().toString();
        log.warn("Optimistic locking conflict traceId={}", traceId, exception);
        return ResponseEntity.status(ErrorCode.CONVERSATION_STATE_OUTDATED.getHttpStatus()).body(Map.of(
                "code", ErrorCode.CONVERSATION_STATE_OUTDATED.name(),
                "message", ErrorCode.CONVERSATION_STATE_OUTDATED.getMessage(),
                "traceId", traceId));
    }

}
