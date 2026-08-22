package iuh.fit.taxonomyservice.model;

public enum EntityType {
    CONTACT,
    COMPANY,
    CONVERSATION,
    // knowledge-service (Epic 1.5, knowledge-schema-v0.1.md §2.5) -- gắn tag
    // qua API taxonomy-service có sẵn, không tạo bảng liên kết riêng.
    KNOWLEDGE_CONTENT
}
