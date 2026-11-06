package iuh.fit.conversationservice.model;

/** Trạng thái ticket (cố định trong MVP): yêu cầu của khách đang ở bước nào. */
public enum TicketStatus {
    /** Mới: vừa tạo, chưa ai bắt đầu xử lý. */
    SUBMITTED,
    /** Đang xử lý. */
    IN_PROGRESS,
    /** Chờ khách cung cấp thêm thông tin. */
    WAITING_ON_CUSTOMER,
    /** Đã xử lý (đồng bộ với conversation RESOLVED). */
    RESOLVED
}
