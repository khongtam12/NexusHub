package iuh.fit.knowledgeservice.model;

// Trùng tên + giá trị với KBDocument.ingested_from bên ai-service
// (schema-v0.1.md §5.1 của ai-service, knowledge-schema-v0.1.md §5).
public enum ContentSource {
    MANUAL,
    AGENT_ANSWER_PROMOTED,
    IMPORT
}
