package iuh.fit.conversationservice.exception;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
    UNCATEGORIZED_EXCEPTION(9999, "Uncategorized error"),
    INVALID_KEY(1001, "Invalid key"),
    USER_EXISTED(1002, "User existed"),
    USERNAME_INVALID(1003, "Username must be at least 3 characters"),
    INVALID_PASSWORD(1004, "Password must be at least 8 characters"),
    USER_NOT_EXISTED(1005, "User not existed"),
    UNAUTHENTICATED(1006, "Unauthenticated"),
    USER_EMAIL_EXISTED(1007, "Email already exists"),
    USERNAME_EXISTED(1008, "Username already exists"),
    INVALID_OTP(1009, "OTP code is invalid or expired"),
    USEREMAIL_EXISTED(1010, "Email already exists"),
    OTP_NOT_VERIFIED(1011, "Email OTP has not been verified"),
    PASSWORD_INCORRECT(1012, "Current password is incorrect"),
    CONVERSATION_NOT_EXISTED(1013, "Conversation not found"),
    INVALID_STATUS_TRANSITION(1014, "Invalid conversation status transition"),
    CONVERSATION_STATE_OUTDATED(1015,
            "Conversation data was updated by another session. Please reload the page.",
            HttpStatus.CONFLICT),
    REPORT_ACCESS_DENIED(1016, "You do not have permission to view reports for this workspace", HttpStatus.FORBIDDEN),
    INVALID_REPORT_FILTER(1017, "Invalid report filter"),
    AGENT_STATUS_FORBIDDEN(1018, "You can only change your own status in this workspace", HttpStatus.FORBIDDEN),
    INVALID_AGENT_STATUS(1019, "Status must be ONLINE or AWAY"),
    MACRO_NOT_FOUND(1020, "Macro not found", HttpStatus.NOT_FOUND),
    MACRO_NAME_REQUIRED(1021, "Macro name is required"),
    MACRO_NAME_TOO_LONG(1022, "Macro name must be at most 100 characters"),
    MACRO_NAME_DUPLICATED(1023, "A macro with this name already exists", HttpStatus.CONFLICT),
    MACRO_EMPTY(1024, "Macro must have content or at least one action"),
    MACRO_BODY_TOO_LONG(1025, "Macro content must be at most 5000 characters"),
    MACRO_INVALID_VARIABLE(1026, "Macro content contains an invalid variable"),
    MACRO_INVALID_ACTION(1027, "Invalid macro action"),
    MACRO_INVALID_INBOX(1028, "Team inbox not found in this workspace"),
    SLA_POLICY_NOT_FOUND(1030, "SLA policy not found", HttpStatus.NOT_FOUND),
    SLA_POLICY_NAME_REQUIRED(1031, "SLA policy name is required"),
    SLA_POLICY_NAME_TOO_LONG(1032, "SLA policy name must be at most 100 characters"),
    SLA_POLICY_NAME_DUPLICATED(1033, "An SLA policy with this name already exists", HttpStatus.CONFLICT),
    SLA_POLICY_EMPTY(1034, "SLA policy must have at least one target"),
    SLA_POLICY_INVALID_TARGET(1035, "SLA target must be between 1 minute and 365 days"),
    SLA_POLICY_INVALID_INBOX(1036, "Team inbox not found in this workspace"),
    SLA_POLICY_INBOX_TAKEN(1037, "Team inbox is already assigned to another SLA policy", HttpStatus.CONFLICT),
    SLA_POLICY_SCOPE_REQUIRED(1038, "SLA policy must be default or linked to at least one team inbox"),
    CONVERSATION_SLA_NOT_FOUND(1039, "Conversation has no SLA", HttpStatus.NOT_FOUND),
    TENANT_ACCESS_DENIED(1040, "You do not have permission to access data in this workspace", HttpStatus.FORBIDDEN),
    TICKET_TYPE_NOT_FOUND(1041, "Ticket type not found", HttpStatus.NOT_FOUND),
    TICKET_TYPE_NAME_REQUIRED(1042, "Ticket type name is required"),
    TICKET_TYPE_NAME_TOO_LONG(1043, "Ticket type name must be at most 100 characters"),
    TICKET_TYPE_NAME_DUPLICATED(1044, "A ticket type with this name already exists", HttpStatus.CONFLICT),
    TICKET_TYPE_INVALID(1045, "Icon must be at most 16 characters and description at most 500 characters"),
    TICKET_FIELD_INVALID(1046, "Invalid custom field (name 1-100 chars, unique; select fields require 1-50 options; max 30 fields)"),
    TICKET_FIELD_TYPE_CHANGED(1047, "Cannot change the type of an existing field; delete it and add a new field instead"),
    TICKET_TYPE_IN_USE(1048, "Ticket type is in use; disable it instead of deleting", HttpStatus.CONFLICT),
    TICKET_TYPE_INACTIVE(1049, "Ticket type is disabled"),
    FIN_DEFAULT_TICKET_TYPE_HAS_REQUIRED_FIELDS(1055, "Default ticket type for Fin AI cannot have required fields", HttpStatus.CONFLICT),
    TICKET_NOT_FOUND(1050, "Ticket not found", HttpStatus.NOT_FOUND),
    TICKET_ALREADY_EXISTS(1051, "This conversation is already a ticket", HttpStatus.CONFLICT),
    TICKET_TITLE_REQUIRED(1052, "Ticket title is required"),
    TICKET_TITLE_TOO_LONG(1053, "Ticket title must be at most 200 characters"),
    TICKET_DESCRIPTION_TOO_LONG(1054, "Ticket description must be at most 5000 characters"),
    TICKET_FIELD_VALUE_INVALID(1055, "Invalid custom field value"),
    TICKET_REQUIRED_FIELDS_MISSING(1056, "Please fill in all required fields for this ticket type"),
    INBOX_VIEW_INVALID(1057, "Invalid conversation view"),
    CAMPAIGN_NOT_FOUND(1060, "Campaign not found", HttpStatus.NOT_FOUND),
    CAMPAIGN_NAME_REQUIRED(1061, "Campaign name is required"),
    CAMPAIGN_NAME_TOO_LONG(1062, "Campaign name must be at most 150 characters"),
    CAMPAIGN_NAME_DUPLICATED(1063, "A campaign with this name already exists", HttpStatus.CONFLICT),
    CAMPAIGN_NOT_EDITABLE(1064, "Only draft campaigns can be edited, deleted, or scheduled", HttpStatus.CONFLICT),
    CAMPAIGN_INVALID_CHANNEL(1065, "Invalid sender channel or channel does not belong to this workspace"),
    CAMPAIGN_INVALID_SEGMENT(1066, "Segment not found or is not a contact segment"),
    CAMPAIGN_INVALID_INBOX(1067, "Team inbox not found in this workspace"),
    CAMPAIGN_CONTENT_REQUIRED(1068, "Campaign content is required (and subject is required for email)"),
    CAMPAIGN_SENDER_NOT_SENDABLE(1069, "Sender channel is inactive or mailbox does not support sending (only IMAP/SMTP mailboxes are supported)"),
    CAMPAIGN_TOO_MANY_RECIPIENTS(1070, "Segment has too many recipients for a single campaign"),
    CAMPAIGN_NOT_CANCELLABLE(1071, "Only scheduled or sending campaigns can be cancelled", HttpStatus.CONFLICT),
    CAMPAIGN_INVALID_SCHEDULE(1072, "Scheduled time must be in the future"),
    CAMPAIGN_TEST_NOT_SUPPORTED(1073, "Test send is only supported for email campaigns with a valid email address"),
    CAMPAIGN_UNSUBSCRIBE_NOT_FOUND(1074, "Invalid unsubscribe link", HttpStatus.NOT_FOUND),
    OUTBOUND_ACCESS_DENIED(1075, "You do not have permission to perform this Outbound action", HttpStatus.FORBIDDEN),
    CAMPAIGN_AUDIENCE_UNAVAILABLE(1076, "Could not load the segment's recipients, please try again later", HttpStatus.SERVICE_UNAVAILABLE),
    CAMPAIGN_NOT_UNSCHEDULABLE(1077, "Only scheduled campaigns that have not started sending can be moved back to draft", HttpStatus.CONFLICT),
    EMAIL_TEMPLATE_NOT_FOUND(1078, "Email template not found", HttpStatus.NOT_FOUND),
    EMAIL_TEMPLATE_IN_USE(1079, "Email template is used by an auto-reply rule", HttpStatus.CONFLICT),
    CANNOT_DEACTIVATE_DEFAULT_INBOX(1080, "Default inbox cannot be deactivated", HttpStatus.BAD_REQUEST),
    INBOX_HAS_OPEN_CONVERSATIONS(1081, "Inbox still has open conversations; please resolve them or transfer them to the default inbox", HttpStatus.BAD_REQUEST),
    PLAN_UPGRADE_REQUIRED(1082, "Current plan does not include this feature", HttpStatus.FORBIDDEN),
    PLAN_ENTITLEMENTS_UNAVAILABLE(1083, "Plan entitlements are temporarily unavailable", HttpStatus.SERVICE_UNAVAILABLE),
    AGENT_NOT_IN_INBOX(1084, "Teammate is not a member of this conversation's team inbox"),
    TICKET_ACCESS_DENIED(1085, "You are not a member of the team inbox handling this ticket", HttpStatus.FORBIDDEN),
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
