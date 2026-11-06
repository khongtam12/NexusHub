package iuh.fit.conversationservice.model;

public enum SlaTargetStatus {
    /** Đang đếm. */
    ACTIVE,
    /** Hoàn thành trước hạn. */
    MET,
    /** Quá hạn (vẫn ghi completedAt khi hoàn thành để biết trễ bao lâu). */
    BREACHED,
    /** Không còn áp dụng: bị gỡ, hoặc hội thoại đóng trước khi phản hồi. */
    CANCELLED
}
