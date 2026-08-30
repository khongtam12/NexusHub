package iuh.fit.knowledgeservice.dto.request;

// knowledge-api-contract-v0.1.md §2 -- bulk chỉ áp dụng cho KnowledgeContent,
// không áp dụng cho KnowledgeFolder ở P1 (đã xác nhận với người dùng).
//
// SET_FIN_ENABLED/SET_COPILOT_ENABLED thêm ở B0.4
// (knowledge-b0-index-sync-fix-plan-v0.1.md §4) -- cần field `channelValue`
// (true/false) đi kèm trong BulkContentActionRequest, xử lý qua đúng
// KnowledgeContentService.updateContent() (không tự set field + save thẳng
// -- làm vậy sẽ tái tạo lại lỗi B0-A ở một lối vào mới).
//
// SET_HELPCENTER_ENABLED thêm ở Giai đoạn C5 (knowledge-w1-master-execution-
// plan-v1.0.md, N11) -- cùng khuôn channelValue, cùng đi qua updateContent()
// để B1.2 tự chặn item không phải PUBLIC_ARTICLE (item sai loại lỗi lẻ,
// không chặn cả lô).
public enum BulkActionType {
    PUBLISH,
    ARCHIVE,
    DELETE,
    MOVE,
    SET_FIN_ENABLED,
    SET_COPILOT_ENABLED,
    SET_HELPCENTER_ENABLED
}
