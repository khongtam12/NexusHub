package iuh.fit.identityservice.exception;

import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<Map<String, String>> handlingUnsupportedMethod(HttpRequestMethodNotSupportedException exception) {
        return ResponseEntity.status(exception.getStatusCode())
                .headers(exception.getHeaders())
                .body(Map.of(
                        "code", "METHOD_NOT_ALLOWED",
                        "message", "This HTTP method is not supported for the requested endpoint.",
                        "traceId", UUID.randomUUID().toString()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MissingServletRequestParameterException.class})
    ResponseEntity<Map<String, String>> handlingMalformedRequest() {
        return ResponseEntity.badRequest().body(Map.of(
                "code", ErrorCode.INVALID_REQUEST.name(),
                "message", ErrorCode.INVALID_REQUEST.getMessage(),
                "traceId", UUID.randomUUID().toString()));
    }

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
    ResponseEntity<Map<String, Object>> handlingValidation(MethodArgumentNotValidException exception) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        ErrorCode firstErrorCode = null;
        String firstMessage = null;

        for (FieldError fieldError : exception.getBindingResult().getFieldErrors()) {
            String rawKey = fieldError.getDefaultMessage();
            ErrorCode resolved = resolveErrorCode(rawKey);
            String message = resolved != null
                    ? resolved.getMessage()
                    : (rawKey != null && !rawKey.isBlank() ? rawKey : ErrorCode.INVALID_REQUEST.getMessage());

            if (firstErrorCode == null) {
                firstErrorCode = resolved != null ? resolved : ErrorCode.INVALID_KEY;
                firstMessage = message;
            }
            fieldErrors.putIfAbsent(fieldError.getField(), message);
        }

        if (firstErrorCode == null) {
            firstErrorCode = ErrorCode.INVALID_REQUEST;
            firstMessage = firstErrorCode.getMessage();
        }

        String traceId = UUID.randomUUID().toString();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", firstErrorCode.name());
        body.put("message", firstMessage);
        body.put("fieldErrors", fieldErrors);
        body.put("traceId", traceId);
        return ResponseEntity.badRequest().body(body);
    }

    private ErrorCode resolveErrorCode(String enumKey) {
        if (enumKey == null || enumKey.isBlank()) {
            return null;
        }
        try {
            return ErrorCode.valueOf(enumKey);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
