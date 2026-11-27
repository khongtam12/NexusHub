package iuh.fit.identityservice.exception;

public enum ErrorCode {
    UNCATEGORIZED_EXCEPTION(9999, "Uncategorized error"),
    INVALID_KEY(1001, "Invalid key"),
    USER_EXISTED(1002, "User existed"),
    USERNAME_INVALID(1003, "Username must be at least 3 characters"),
    INVALID_PASSWORD(1004, "Password must be at least 8 characters"),
    USER_NOT_EXISTED(1005, "User not existed"),
    UNAUTHENTICATED(1006, "Incorrect email or password. Please check your credentials and try again."),
    USER_EMAIL_EXISTED(1007, "Email already exists."),
    USERNAME_EXISTED(1008, "Username already exists."),
    INVALID_OTP(1009, "Invalid or expired verification code."),
    USEREMAIL_EXISTED(1010, "Email already exists."),
    OTP_NOT_VERIFIED(1011, "Email address has not been verified yet."),
    PASSWORD_INCORRECT(1012, "Current password is incorrect."),
    GOOGLE_TOKEN_INVALID(1013, "Invalid or expired Google sign-in token."),
    GOOGLE_EMAIL_NOT_VERIFIED(1014, "Your Google email address is not verified."),
    ADMIN_CANNOT_CHANGE_OWN_ROLE(1015, "You cannot change your own system role."),
    ADMIN_LAST_SUPER_ADMIN(1016, "Cannot demote the last SUPER_ADMIN account."),
    ADMIN_CANNOT_CHANGE_OWN_STATUS(1017, "You cannot change your own account status."),
    ADMIN_UNSUPPORTED_STATUS(1018, "Admin can only set account status to ACTIVE or SUSPENDED."),
    ADMIN_ROLE_NOT_ADMIN(1019, "Role must be SUPPORT_ADMIN or SUPER_ADMIN."),
    ADMIN_TARGET_NOT_ADMIN(1020,
            "Cannot promote a customer account to admin. Create a separate operator account."),
    PASSWORD_UNCHANGED(1022, "New password must be different from your current password."),
    ACCOUNT_SUSPENDED(1021,
            "Your account has been suspended. Please contact your workspace administrator for help."),
    PASSWORD_RESET_TARGET_SUSPENDED(1023,
            "This account is suspended. Unsuspend the account before sending a password reset code."),
    PASSWORD_RESET_TARGET_ADMIN(1024,
            "Password reset codes cannot be sent to admin accounts through this action."),
    PROFILE_FIRST_NAME_INVALID(1025, "First name is required and must not exceed 120 characters."),
    PROFILE_LAST_NAME_INVALID(1026, "Last name must not exceed 120 characters."),
    PROFILE_AVATAR_URL_INVALID(1027, "Avatar URL must be a valid http(s) URL under 500 characters."),
    SESSION_NOT_FOUND(1028, "Session not found."),
    SESSION_IS_CURRENT(1029, "Cannot revoke the active session. Sign out instead."),
    SESSION_CURRENT_UNKNOWN(1030, "Could not identify the current session. Please sign in again."),
    WORKSPACE_ACTION_FORBIDDEN(1032, "You do not have permission to perform this action."),
    TOO_MANY_ATTEMPTS(1031, "Too many failed attempts. Please wait 15 minutes and try again."),
    EMAIL_REQUIRED(1033, "Work email is required."),
    INVALID_EMAIL(1034, "Enter a valid email address."),
    PASSWORD_REQUIRED(1035, "Password is required."),
    PASSWORD_TOO_LONG(1036, "Password must not exceed 200 characters."),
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
