package iuh.fit.membershipservice.exception;

public enum ErrorCode {
    INVITATION_NOT_FOUND(404, "Invitation not found"),
    INVITATION_EXPIRED(410, "Invitation has expired"),
    INVITATION_ACCEPTED(409, "Invitation has already been accepted"),
    INVALID_TOKEN(401, "Invalid invitation token"),
    USER_NOT_FOUND(404, "User not found with this email"),
    UNCATEGORIZED_EXCEPTION(500, "Lỗi hệ thống, vui lòng thử lại"),
    INVALID_KEY(400, "Key không hợp lệ");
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
