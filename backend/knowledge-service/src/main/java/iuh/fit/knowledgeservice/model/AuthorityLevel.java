package iuh.fit.knowledgeservice.model;

// Trùng tên + giá trị với app/schemas/entities.py::AuthorityLevel bên ai-service
// (knowledge-schema-v0.1.md §5) -- cố ý để map 1-1 không cần bảng chuyển đổi.
public enum AuthorityLevel {
    OFFICIAL_POLICY,
    PRODUCT_DOC,
    FAQ,
    AGENT_TRANSCRIPT,
    EXTERNAL_CONTRIBUTED
}
