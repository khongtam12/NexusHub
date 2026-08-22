package iuh.fit.knowledgeservice.model;

// Trùng tên + giá trị với app/schemas/entities.py::Visibility bên ai-service
// (knowledge-schema-v0.1.md §5) -- cố ý để map 1-1 không cần bảng chuyển đổi.
public enum Visibility {
    PUBLIC,
    INTERNAL,
    AGENT_ONLY;

    // B1.0 (knowledge-b1-backend-prep-plan-v0.1.md §11.4/§11.5) -- điểm suy
    // `visibility` DUY NHẤT từ `type`, dùng cả ở KnowledgeContentService
    // (tạo content thủ công) lẫn KnowledgeSourceService (tạo content từ
    // import). Không còn là cổng ACL chặn track khách hàng -- cổng thật là
    // `finEnabled`/`copilotEnabled` (ai-service lọc theo channel, không phải
    // theo visibility). AGENT_ONLY nằm ngoài ánh xạ này -- dormant, chỉ đặt
    // được thẳng trong DB (ownerId luôn null trong mọi luồng hiện tại).
    public static Visibility fromContentType(ContentType type) {
        return type == ContentType.PUBLIC_ARTICLE ? PUBLIC : INTERNAL;
    }
}
