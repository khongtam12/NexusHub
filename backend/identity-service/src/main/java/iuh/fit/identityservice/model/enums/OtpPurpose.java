package iuh.fit.identityservice.model.enums;

/**
 * Mục đích của một mã OTP. Mỗi luồng chỉ được chấp nhận mã phát cho chính nó: nếu không, mã đặt
 * lại mật khẩu sẽ dùng được để đăng nhập qua /verify-otp, và mã xác minh đăng ký sẽ dùng được để
 * đặt lại mật khẩu.
 */
public enum OtpPurpose {
    EMAIL_VERIFICATION,
    PASSWORD_RESET
}
