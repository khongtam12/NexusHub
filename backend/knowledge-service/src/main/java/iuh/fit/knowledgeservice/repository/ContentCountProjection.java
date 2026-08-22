package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.ContentType;

// B1.1 (knowledge-b1-backend-prep-plan-v0.1.md §3.3) -- interface projection
// cho KnowledgeContentRepository::countByTypeAndSource, gộp ở tầng DB (GROUP
// BY), không duyệt toàn bộ bản ghi rồi gộp trong Java.
public interface ContentCountProjection {
    ContentType getType();

    String getSourceId();

    Long getTotalActive();

    Long getFinCount();

    Long getCopilotCount();

    Long getHelpcenterCount();
}
