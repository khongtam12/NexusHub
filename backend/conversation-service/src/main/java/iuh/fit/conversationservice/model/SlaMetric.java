package iuh.fit.conversationservice.model;

public enum SlaMetric {
    /** Phản hồi lần đầu: từ khi cần người xử lý tới khi agent gửi tin đầu tiên. */
    FIRST_RESPONSE,
    /** Phản hồi các lần sau: từ khi khách nhắn (sau khi agent đã trả lời) tới khi agent trả lời tiếp. */
    NEXT_RESPONSE,
    /** Thời gian xử lý: từ khi cần người xử lý (hoặc mở lại) tới khi hội thoại Resolved. */
    RESOLUTION
}
