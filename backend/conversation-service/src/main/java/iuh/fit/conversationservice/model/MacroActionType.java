package iuh.fit.conversationservice.model;

/**
 * Các thao tác một macro có thể kèm theo. Frontend thực thi từng action bằng API có sẵn
 * sau khi tin nhắn được gửi thành công, backend chỉ lưu và validate cấu hình.
 */
public enum MacroActionType {
    /** params.agentId; để trống nghĩa là bỏ assign. */
    ASSIGN_TEAMMATE,
    /** params.inboxId (bắt buộc, phải thuộc tenant). */
    ASSIGN_TEAM_INBOX,
    /** params.tagId (bắt buộc). */
    ADD_TAG,
    /** params.status, MVP chỉ chấp nhận RESOLVED. */
    SET_STATUS
}
