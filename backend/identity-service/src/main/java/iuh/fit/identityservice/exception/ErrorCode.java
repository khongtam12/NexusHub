package iuh.fit.identityservice.exception;

public enum ErrorCode {
    UNCATEGORIZED_EXCEPTION(9999, "Uncategorized error"),
    INVALID_KEY(1001, "Invalid key"),
    USER_EXISTED(1002, "User existed"),
    USERNAME_INVALID(1003, "Username must be at least 3 characters"),
    INVALID_PASSWORD(1004, "Password must be at least 8 characters"),
    USER_NOT_EXISTED(1005, "User not existed"),
    UNAUTHENTICATED(1006, "Xác thực không thành công. Vui lòng kiểm tra lại thông tin đăng nhập."),
    USER_EMAIL_EXISTED(1007, "Email đã tồn tại"),
    USERNAME_EXISTED(1008, "Tên đăng nhập đã tồn tại"),
    INVALID_OTP(1009, "Mã OTP không hợp lệ hoặc đã hết hạn"),
    USEREMAIL_EXISTED(1010, "Email đã tồn tại"),
    OTP_NOT_VERIFIED(1011, "Email chưa được xác thực OTP"),
    PASSWORD_INCORRECT(1012, "Mật khẩu hiện tại không chính xác"),
    GOOGLE_TOKEN_INVALID(1013, "Token Google không hợp lệ hoặc đã hết hạn"),
    GOOGLE_EMAIL_NOT_VERIFIED(1014, "Email Google chưa được xác thực"),
    ADMIN_CANNOT_CHANGE_OWN_ROLE(1015, "Không thể tự thay đổi vai trò hệ thống của chính mình"),
    ADMIN_LAST_SUPER_ADMIN(1016, "Không thể hạ cấp SUPER_ADMIN cuối cùng của hệ thống"),
    ADMIN_CANNOT_CHANGE_OWN_STATUS(1017, "Không thể tự thay đổi trạng thái tài khoản của chính mình"),
    ADMIN_UNSUPPORTED_STATUS(1018, "Admin chỉ được đặt trạng thái ACTIVE hoặc SUSPENDED"),
    ADMIN_ROLE_NOT_ADMIN(1019, "Vai trò phải là SUPPORT_ADMIN hoặc SUPER_ADMIN"),
    ADMIN_TARGET_NOT_ADMIN(1020,
            "Không thể phong tài khoản khách hàng thành admin. Hãy tạo tài khoản vận hành riêng."),
    PASSWORD_UNCHANGED(1022, "Mật khẩu mới phải khác mật khẩu hiện tại"),
    ACCOUNT_SUSPENDED(1021,
            "Tài khoản của bạn đã bị tạm khoá. Vui lòng liên hệ quản trị viên để được hỗ trợ."),
    PASSWORD_RESET_TARGET_SUSPENDED(1023,
            "Tài khoản đang bị khoá. Mở khoá tài khoản trước khi gửi mã đặt lại mật khẩu."),
    PASSWORD_RESET_TARGET_ADMIN(1024,
            "Không gửi mã đặt lại mật khẩu cho tài khoản quản trị qua thao tác này."),
    PROFILE_FIRST_NAME_INVALID(1025, "Tên không được để trống và tối đa 120 ký tự"),
    PROFILE_LAST_NAME_INVALID(1026, "Họ tối đa 120 ký tự"),
    PROFILE_AVATAR_URL_INVALID(1027, "Ảnh đại diện phải là URL http(s) và tối đa 500 ký tự"),
    SESSION_NOT_FOUND(1028, "Không tìm thấy phiên đăng nhập"),
    SESSION_IS_CURRENT(1029, "Không thể thu hồi phiên đang dùng. Hãy đăng xuất thay vì thu hồi"),
    SESSION_CURRENT_UNKNOWN(1030, "Không xác định được phiên hiện tại. Hãy đăng nhập lại rồi thử lại"),
    WORKSPACE_ACTION_FORBIDDEN(1032, "Bạn không có quyền thực hiện thao tác này."),
    TOO_MANY_ATTEMPTS(1031, "Bạn đã thử quá nhiều lần. Vui lòng thử lại sau 15 phút."),
    INVALID_REQUEST(400, "Invalid request");

    private final int code;
    private final String message;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

    public int getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }
}
