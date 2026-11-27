package iuh.fit.membershipservice.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Objects;
import java.util.Map;
import java.util.UUID;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    // Catch-all cho các exception không mong muốn → luôn 500
    @ExceptionHandler(value = Exception.class)
    ResponseEntity<Map<String, String>> handlingRuntimeException(Exception exception) {
        String traceId = UUID.randomUUID().toString();
        log.error("Unhandled exception in membership-service traceId={}", traceId, exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                "code", "INTERNAL_ERROR",
                "message", "An unexpected error occurred. Please try again.",
                "traceId", traceId));
    }

    // AppException → dùng đúng HTTP status từ ErrorCode (404, 409, 410, ...)
    @ExceptionHandler(value = AppException.class)
    ResponseEntity<Map<String, String>> handlingAppException(AppException exception) {
        ErrorCode errorCode = exception.getErrorCode();
        HttpStatus httpStatus;
        try {
            httpStatus = HttpStatus.valueOf(errorCode.getCode());
        } catch (IllegalArgumentException e) {
            httpStatus = HttpStatus.BAD_REQUEST;
        }
        String traceId = UUID.randomUUID().toString();
        return ResponseEntity.status(httpStatus).body(Map.of(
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
