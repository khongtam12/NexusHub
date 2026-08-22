package iuh.fit.knowledgeservice.dto.response;

import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.ContentType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// B1.1 (knowledge-b1-backend-prep-plan-v0.1.md §3) -- 1 dòng = 1 cặp (type x
// nguồn gốc), khớp 1 card trên trang Sources (F2) của Intercom, vd. "Public
// articles -- Intercom -- 1 article". Mang cả 4 con số cùng lúc thay vì nhận
// tham số `channel` -- FE đổi tab chỉ đọc cột khác, không round-trip.
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ContentCountResponse {
    private ContentType type;
    private String origin; // "MANUAL" | "IMPORT"
    private String sourceId;
    private String sourceName;
    private ConnectorKind connectorKind;

    // "All sources" -- DRAFT + PUBLISHED (loại ARCHIVED).
    private long totalActive;
    // "AI Agent" -- PUBLISHED và finEnabled=true (đúng bằng tập chunk thật
    // trong Qdrant/OpenSearch mà Fin dùng được, sau B0).
    private long finCount;
    // "Copilot" -- PUBLISHED và copilotEnabled=true.
    private long copilotCount;
    // "Help Center" -- PUBLISHED, helpcenterEnabled=true, type=PUBLIC_ARTICLE.
    private long helpcenterCount;
}
