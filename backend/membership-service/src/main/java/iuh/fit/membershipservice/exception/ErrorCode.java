package iuh.fit.membershipservice.exception;

public enum ErrorCode {
    INVITATION_NOT_FOUND(404, "Invitation not found"),
    INVITATION_EXPIRED(410, "Invitation has expired"),
    INVITATION_ACCEPTED(409, "Invitation has already been accepted"),
    INVALID_TOKEN(401, "Invalid invitation token"),
    USER_NOT_FOUND(404, "User not found with this email"),
    UNCATEGORIZED_EXCEPTION(500, "Lỗi hệ thống, vui lòng thử lại"),
    INVALID_KEY(400, "Key không hợp lệ"),
    INVALID_INVITATION(400,"Inval"),
    MEMBER_NOT_EXISTED(400,"Member not existed"),
    UNAUTHORIZED(403, "Unauthorized"),
    ROLE_ALREADY_EXISTS(409, "Role already exists"),
    ROLE_NOT_FOUND(404, "Role not found"),
    CANNOT_DELETE_SYSTEM_ROLE(400, "Cannot delete system role"),
    CANNOT_EDIT_SYSTEM_ROLE(400, "Cannot edit system role"),
    OWNER_ROLE_NOT_ASSIGNABLE(400, "The owner role can only be assigned in Workspace owners"),
    ALREADY_OWNER(409, "This teammate is already an owner"),
    NOT_AN_OWNER(400, "This teammate is not an owner"),
    LAST_OWNER(409, "A workspace must keep at least one active owner"),
    MEMBER_NOT_ELIGIBLE(400, "Only active full seat teammates can become owners"),
    AGENT_LIMIT_REACHED(409, "This workspace has reached the active teammate limit for its plan"),
    SUBSCRIPTION_EXPIRED(403, "Your subscription has expired. Renew before adding teammates."),
    SUBSCRIPTION_SUSPENDED(403, "Workspace subscription is suspended. Contact support."),
    PLAN_ENTITLEMENTS_UNAVAILABLE(503, "The workspace plan limit is temporarily unavailable");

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
