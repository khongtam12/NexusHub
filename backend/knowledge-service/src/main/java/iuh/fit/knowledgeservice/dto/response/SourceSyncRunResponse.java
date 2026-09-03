package iuh.fit.knowledgeservice.dto.response;

import iuh.fit.knowledgeservice.model.SourceSyncRunStatus;
import lombok.*;

import java.time.LocalDateTime;

// Giai đoạn D7 (knowledge-w1-master-execution-plan-v1.0.md, §4.5 v0.1) --
// UI poll 2s khi status = RUNNING để hiển thị tiến độ. Bất biến các số phải
// thoả: found = created + updated + unchanged + skipped + failed.
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SourceSyncRunResponse {
    private String id;
    private String sourceId;
    private SourceSyncRunStatus status;
    private int pagesFound;
    private int pagesCreated;
    private int pagesUpdated;
    private int pagesUnchanged;
    private int pagesSkipped;
    // Giai đoạn G0.1 -- tập con của pagesSkipped đã đổi thật trên site nhưng
    // bị bỏ qua vì content đang PUBLISHED (autoPublish=false).
    private int pagesChangedButSkipped;
    private int pagesFailed;
    private int pagesMissing;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    private String lastError;
    private String triggeredBy;
    private LocalDateTime createdAt;
}
