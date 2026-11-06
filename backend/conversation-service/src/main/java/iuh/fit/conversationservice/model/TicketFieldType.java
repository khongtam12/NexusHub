package iuh.fit.conversationservice.model;

/** Kiểu trường tuỳ chỉnh của loại ticket. */
public enum TicketFieldType {
    /** Chuỗi, tối đa 1000 ký tự. */
    TEXT,
    /** Số. */
    NUMBER,
    /** Chọn một giá trị trong options. */
    SELECT,
    /** Ngày dạng yyyy-MM-dd. */
    DATE,
    /** Có/không. */
    BOOLEAN
}
