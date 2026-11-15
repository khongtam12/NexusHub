package iuh.fit.conversationservice.exception;

import iuh.fit.conversationservice.dto.response.ApiResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Objects;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(value = Exception.class)
    ResponseEntity<ApiResponse<?>> handlingException(Exception exception) {
        log.error("Unhandled exception", exception);
        String detail = exception.getMessage() != null && !exception.getMessage().isBlank()
                ? exception.getMessage()
                : ErrorCode.UNCATEGORIZED_EXCEPTION.getMessage();
        return ResponseEntity.badRequest().body(
                ApiResponse.builder()
                        .status(ErrorCode.UNCATEGORIZED_EXCEPTION.getCode())
                        .error(ErrorCode.UNCATEGORIZED_EXCEPTION.name())
                        .message(detail)
                        .build());
    }

    @ExceptionHandler(value = IllegalArgumentException.class)
    ResponseEntity<ApiResponse<?>> handlingIllegalArgumentException(IllegalArgumentException exception) {
        return ResponseEntity.badRequest().body(
                ApiResponse.builder()
                        .status(ErrorCode.INVALID_KEY.getCode())
                        .error(ErrorCode.INVALID_KEY.name())
                        .message(exception.getMessage())
                        .build());
    }

    @ExceptionHandler(value = AppException.class)
    ResponseEntity<ApiResponse<?>> handlingAppException(AppException exception) {
        ErrorCode errorCode = exception.getErrorCode();
        String message = exception.getMessage() != null && !exception.getMessage().isBlank()
                ? exception.getMessage()
                : errorCode.getMessage();
        return ResponseEntity.status(errorCode.getHttpStatus()).body(
                ApiResponse.builder()
                        .status(errorCode.getCode())
                        .error(errorCode.name())
                        .message(message)
                        .build());
    }

    @ExceptionHandler(value = MethodArgumentNotValidException.class)
    ResponseEntity<ApiResponse<?>> handlingValidation(MethodArgumentNotValidException exception) {
        String enumKey = Objects.requireNonNull(exception.getFieldError()).getDefaultMessage();
        ErrorCode errorCode = ErrorCode.INVALID_KEY;
        try {
            errorCode = ErrorCode.valueOf(enumKey);
        } catch (IllegalArgumentException e) {
            // keep default
        }

        return ResponseEntity.badRequest().body(
                ApiResponse.builder()
                        .status(errorCode.getCode())
                        .error(errorCode.name())
                        .message(errorCode.getMessage())
                        .build());
    }

    @ExceptionHandler(value = ObjectOptimisticLockingFailureException.class)
    ResponseEntity<ApiResponse<?>> handlingOptimisticLockingFailure(ObjectOptimisticLockingFailureException exception) {
        log.error("Optimistic locking conflict", exception);
        return ResponseEntity.status(ErrorCode.CONVERSATION_STATE_OUTDATED.getHttpStatus()).body(
                ApiResponse.builder()
                        .status(ErrorCode.CONVERSATION_STATE_OUTDATED.getCode())
                        .error(ErrorCode.CONVERSATION_STATE_OUTDATED.name())
                        .message(ErrorCode.CONVERSATION_STATE_OUTDATED.getMessage())
                        .build());
    }

}
