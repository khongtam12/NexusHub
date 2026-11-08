package iuh.fit.conversationservice.exception;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
    UNCATEGORIZED_EXCEPTION(9999, "Uncategorized error"),
    INVALID_KEY(1001, "Invalid key"),
    USER_EXISTED(1002, "User existed"),
    USERNAME_INVALID(1003, "Username must be at least 3 characters"),
    INVALID_PASSWORD(1004, "Password must be at least 8 characters"),
    USER_NOT_EXISTED(1005, "User not existed"),
    UNAUTHENTICATED(1006, "Unauthenticate"),
    USER_EMAIL_EXISTED(1007, "Email đã tồn tại"),
    USERNAME_EXISTED(1008, "Tên đăng nhập đã tồn tại"),
    INVALID_OTP(1009, "Mã OTP không hợp lệ hoặc đã hết hạn"),
    USEREMAIL_EXISTED(1010, "Email đã tồn tại"),
    OTP_NOT_VERIFIED(1011, "Email chưa được xác thực OTP"),
    PASSWORD_INCORRECT(1012, "Mật khẩu hiện tại không chính xác"),
    CONVERSATION_NOT_EXISTED(1013, "Conversation not existed"),
    INVALID_STATUS_TRANSITION(1014, "Invalid conversation status transition"),
    CONVERSATION_STATE_OUTDATED(1015,
            "Dữ liệu cuộc hội thoại đã được cập nhật bởi một phiên làm việc khác. Vui lòng tải lại trang.",
            HttpStatus.CONFLICT),
    REPORT_ACCESS_DENIED(1016, "Bạn không có quyền xem báo cáo của workspace này", HttpStatus.FORBIDDEN),
    INVALID_REPORT_FILTER(1017, "Bộ lọc báo cáo không hợp lệ"),
    AGENT_STATUS_FORBIDDEN(1018, "Bạn chỉ có thể đổi trạng thái của chính mình trong workspace này", HttpStatus.FORBIDDEN),
    INVALID_AGENT_STATUS(1019, "Trạng thái phải là ONLINE hoặc AWAY"),
    CANNOT_DEACTIVATE_DEFAULT_INBOX(1020, "Hòm thư mặc định không thể vô hiệu hóa", HttpStatus.BAD_REQUEST),
    INBOX_HAS_OPEN_CONVERSATIONS(1021, "Hòm thư còn hội thoại đang mở, vui lòng giải quyết hết hoặc chọn chuyển sang hòm thư mặc định", HttpStatus.BAD_REQUEST),
    INVALID_REQUEST(400, "Invalid request");

    private final int code;
    private final String message;
    private final HttpStatus httpStatus;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
        this.httpStatus = HttpStatus.BAD_REQUEST;

    }

    ErrorCode(int code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }

    public int getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }

    public HttpStatus getHttpStatus() {
        return httpStatus;
    }
}
