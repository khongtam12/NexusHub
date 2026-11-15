package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.exception.ChannelNotFoundException;
import iuh.fit.channelservice.exception.EmailChannelConflictException;
import iuh.fit.channelservice.exception.ChannelApiException;
import iuh.fit.channelservice.exception.PlanEntitlementException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.nio.charset.StandardCharsets;

@RestControllerAdvice(assignableTypes = ChannelController.class)
@Slf4j
public class ChannelControllerAdvice {

    private static final MediaType TEXT_UTF8 = new MediaType("text", "plain", StandardCharsets.UTF_8);

    @ExceptionHandler(ChannelNotFoundException.class)
    public ResponseEntity<String> notFound(ChannelNotFoundException ex) {
        return text(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    public ResponseEntity<String> badRequest(RuntimeException ex) {
        return text(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    /** Nền tảng kênh ngoài từ chối (Telegram: token sai...): trả nguyên lý do cho người dùng. */
    @ExceptionHandler(ChannelApiException.class)
    public ResponseEntity<String> channelApiRejected(ChannelApiException ex) {
        return text(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(EmailChannelConflictException.class)
    public ResponseEntity<String> emailChannelConflict(EmailChannelConflictException ex) {
        return text(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(PlanEntitlementException.class)
    public ResponseEntity<String> planEntitlement(PlanEntitlementException ex) {
        return text(ex.getStatus(), ex.getMessage());
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<String> conflict(ObjectOptimisticLockingFailureException ex) {
        return text(HttpStatus.CONFLICT, "Kênh vừa được thay đổi ở nơi khác, tải lại rồi thử lại.");
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<String> missingHeader(MissingRequestHeaderException ex) {
        return text(HttpStatus.BAD_REQUEST, "Thiếu header " + ex.getHeaderName());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<String> unreadable(HttpMessageNotReadableException ex) {
        return text(HttpStatus.BAD_REQUEST, "Dữ liệu gửi lên không đọc được");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<String> unexpected(Exception ex) {
        if (ex instanceof ErrorResponse errorResponse) {
            return text(errorResponse.getStatusCode(), ex.getMessage());
        }
        log.error("Lỗi không lường trước ở API kênh: {}", ex.getMessage(), ex);
        return text(HttpStatus.INTERNAL_SERVER_ERROR, "Lỗi hệ thống, vui lòng thử lại sau.");
    }

    private ResponseEntity<String> text(HttpStatusCode status, String message) {
        return ResponseEntity.status(status).contentType(TEXT_UTF8).body(message);
    }
}
