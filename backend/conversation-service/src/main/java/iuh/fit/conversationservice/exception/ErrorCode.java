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
    MACRO_NOT_FOUND(1020, "Macro không tồn tại", HttpStatus.NOT_FOUND),
    MACRO_NAME_REQUIRED(1021, "Tên macro không được để trống"),
    MACRO_NAME_TOO_LONG(1022, "Tên macro tối đa 100 ký tự"),
    MACRO_NAME_DUPLICATED(1023, "Tên macro đã tồn tại", HttpStatus.CONFLICT),
    MACRO_EMPTY(1024, "Macro phải có nội dung hoặc ít nhất một action"),
    MACRO_BODY_TOO_LONG(1025, "Nội dung macro tối đa 5000 ký tự"),
    MACRO_INVALID_VARIABLE(1026, "Nội dung macro chứa biến không hợp lệ"),
    MACRO_INVALID_ACTION(1027, "Action của macro không hợp lệ"),
    MACRO_INVALID_INBOX(1028, "Team inbox không tồn tại trong workspace"),
    SLA_POLICY_NOT_FOUND(1030, "SLA policy không tồn tại", HttpStatus.NOT_FOUND),
    SLA_POLICY_NAME_REQUIRED(1031, "Tên SLA policy không được để trống"),
    SLA_POLICY_NAME_TOO_LONG(1032, "Tên SLA policy tối đa 100 ký tự"),
    SLA_POLICY_NAME_DUPLICATED(1033, "Tên SLA policy đã tồn tại", HttpStatus.CONFLICT),
    SLA_POLICY_EMPTY(1034, "SLA policy phải có ít nhất một mục tiêu"),
    SLA_POLICY_INVALID_TARGET(1035, "Mục tiêu SLA phải từ 1 phút đến 365 ngày"),
    SLA_POLICY_INVALID_INBOX(1036, "Team inbox không tồn tại trong workspace"),
    SLA_POLICY_INBOX_TAKEN(1037, "Team inbox đã thuộc một SLA policy khác", HttpStatus.CONFLICT),
    SLA_POLICY_SCOPE_REQUIRED(1038, "SLA policy phải là mặc định hoặc gắn với ít nhất một team inbox"),
    CONVERSATION_SLA_NOT_FOUND(1039, "Hội thoại không có SLA", HttpStatus.NOT_FOUND),
    TENANT_ACCESS_DENIED(1040, "Không có quyền truy cập dữ liệu của workspace này", HttpStatus.FORBIDDEN),
    TICKET_TYPE_NOT_FOUND(1041, "Loại ticket không tồn tại", HttpStatus.NOT_FOUND),
    TICKET_TYPE_NAME_REQUIRED(1042, "Tên loại ticket không được để trống"),
    TICKET_TYPE_NAME_TOO_LONG(1043, "Tên loại ticket tối đa 100 ký tự"),
    TICKET_TYPE_NAME_DUPLICATED(1044, "Tên loại ticket đã tồn tại", HttpStatus.CONFLICT),
    TICKET_TYPE_INVALID(1045, "Icon tối đa 16 ký tự, mô tả tối đa 500 ký tự"),
    TICKET_FIELD_INVALID(1046, "Trường tuỳ chỉnh không hợp lệ (tên 1-100 ký tự, không trùng; trường chọn cần 1-50 lựa chọn; tối đa 30 trường)"),
    TICKET_FIELD_TYPE_CHANGED(1047, "Không đổi được kiểu của trường đã có; hãy xoá trường và thêm trường mới"),
    TICKET_TYPE_IN_USE(1048, "Loại ticket đang được dùng; hãy tắt loại này thay vì xoá", HttpStatus.CONFLICT),
    TICKET_TYPE_INACTIVE(1049, "Loại ticket đã bị tắt"),
    FIN_DEFAULT_TICKET_TYPE_HAS_REQUIRED_FIELDS(1055, "Loại ticket mặc định cho Fin AI không được có trường bắt buộc", HttpStatus.CONFLICT),
    TICKET_NOT_FOUND(1050, "Ticket không tồn tại", HttpStatus.NOT_FOUND),
    TICKET_ALREADY_EXISTS(1051, "Hội thoại này đã là ticket", HttpStatus.CONFLICT),
    TICKET_TITLE_REQUIRED(1052, "Tiêu đề ticket không được để trống"),
    TICKET_TITLE_TOO_LONG(1053, "Tiêu đề ticket tối đa 200 ký tự"),
    TICKET_DESCRIPTION_TOO_LONG(1054, "Mô tả ticket tối đa 5000 ký tự"),
    TICKET_FIELD_VALUE_INVALID(1055, "Giá trị trường tuỳ chỉnh không hợp lệ"),
    TICKET_REQUIRED_FIELDS_MISSING(1056, "Chưa điền đủ các trường bắt buộc của loại ticket"),
    INBOX_VIEW_INVALID(1057, "View hội thoại không hợp lệ"),
    CAMPAIGN_NOT_FOUND(1060, "Chiến dịch không tồn tại", HttpStatus.NOT_FOUND),
    CAMPAIGN_NAME_REQUIRED(1061, "Tên chiến dịch không được để trống"),
    CAMPAIGN_NAME_TOO_LONG(1062, "Tên chiến dịch tối đa 150 ký tự"),
    CAMPAIGN_NAME_DUPLICATED(1063, "Tên chiến dịch đã tồn tại", HttpStatus.CONFLICT),
    CAMPAIGN_NOT_EDITABLE(1064, "Chỉ sửa, xoá hoặc lên lịch được chiến dịch ở trạng thái nháp", HttpStatus.CONFLICT),
    CAMPAIGN_INVALID_CHANNEL(1065, "Kênh gửi không hợp lệ hoặc không thuộc workspace"),
    CAMPAIGN_INVALID_SEGMENT(1066, "Segment không tồn tại hoặc không phải segment contact"),
    CAMPAIGN_INVALID_INBOX(1067, "Team inbox không tồn tại trong workspace"),
    CAMPAIGN_CONTENT_REQUIRED(1068, "Chiến dịch cần nội dung (email cần thêm tiêu đề)"),
    CAMPAIGN_SENDER_NOT_SENDABLE(1069, "Kênh gửi đang tắt hoặc mailbox chưa gửi được email (chỉ hỗ trợ mailbox IMAP/SMTP)"),
    CAMPAIGN_TOO_MANY_RECIPIENTS(1070, "Segment có quá nhiều người nhận cho một chiến dịch"),
    CAMPAIGN_NOT_CANCELLABLE(1071, "Chỉ huỷ được chiến dịch đã lên lịch hoặc đang gửi", HttpStatus.CONFLICT),
    CAMPAIGN_INVALID_SCHEDULE(1072, "Thời gian gửi phải ở tương lai"),
    CAMPAIGN_TEST_NOT_SUPPORTED(1073, "Gửi thử chỉ áp dụng cho chiến dịch email, cần địa chỉ email hợp lệ"),
    CAMPAIGN_UNSUBSCRIBE_NOT_FOUND(1074, "Link huỷ đăng ký không hợp lệ", HttpStatus.NOT_FOUND),
    OUTBOUND_ACCESS_DENIED(1075, "Bạn không có quyền thực hiện thao tác này với Outbound", HttpStatus.FORBIDDEN),
    CAMPAIGN_AUDIENCE_UNAVAILABLE(1076, "Không lấy được danh sách người nhận của segment, vui lòng thử lại sau", HttpStatus.SERVICE_UNAVAILABLE),
    CAMPAIGN_NOT_UNSCHEDULABLE(1077, "Chỉ đưa về nháp được chiến dịch đã lên lịch và chưa bắt đầu gửi", HttpStatus.CONFLICT),
    EMAIL_TEMPLATE_NOT_FOUND(1078, "Email template không tồn tại", HttpStatus.NOT_FOUND),
    EMAIL_TEMPLATE_IN_USE(1079, "Email template đang được auto-reply rule sử dụng", HttpStatus.CONFLICT),
    CANNOT_DEACTIVATE_DEFAULT_INBOX(1080, "Hòm thư mặc định không thể vô hiệu hóa", HttpStatus.BAD_REQUEST),
    INBOX_HAS_OPEN_CONVERSATIONS(1081, "Hòm thư còn hội thoại đang mở, vui lòng giải quyết hết hoặc chọn chuyển sang hòm thư mặc định", HttpStatus.BAD_REQUEST),
    PLAN_UPGRADE_REQUIRED(1082, "Current plan does not include this feature", HttpStatus.FORBIDDEN),
    PLAN_ENTITLEMENTS_UNAVAILABLE(1083, "Plan entitlements are temporarily unavailable", HttpStatus.SERVICE_UNAVAILABLE),
    AGENT_NOT_IN_INBOX(1084, "Teammate không thuộc team inbox của hội thoại này"),
    TICKET_ACCESS_DENIED(1085, "Bạn không thuộc team inbox đang xử lý ticket này", HttpStatus.FORBIDDEN),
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
