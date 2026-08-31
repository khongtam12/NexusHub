package iuh.fit.knowledgeservice.dto.response;

import iuh.fit.knowledgeservice.model.*;
import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ContentResponse {
    private String id;
    private String tenantId;
    private String folderId;
    private ContentType type;
    private String title;
    private String body;
    private ContentStatus status;
    private Visibility visibility;
    private AuthorityLevel authorityLevel;
    private boolean finEnabled;
    private boolean copilotEnabled;
    private boolean helpcenterEnabled;
    // knowledge-helpcenter-ui-polish-plan-v0.1.md §4 D24/D26 -- hiển thị ở
    // content-metadata-panel ("Shown on Help Center by ... lúc ...").
    private String helpcenterEnabledBy;
    private LocalDateTime helpcenterEnabledAt;
    private String locale;
    private String translationGroupId;
    private ReviewStatus reviewStatus;
    private ContentSource source;
    private String sourceId;
    // Giai đoạn D8 (knowledge-w1-master-execution-plan-v1.0.md) -- URL trang
    // gốc. ai-service đọc field này qua GET /contents/{id} rồi đưa vào chunk
    // payload để citation của Fin trỏ được về đúng trang nguồn.
    private String externalRef;
    // Giai đoạn G0.2/G0.3 (§DEC-1) -- true khi site nguồn đã đổi nhưng content
    // đang PUBLISHED nên không tự ghi đè (pendingHash != null ở entity).
    private boolean hasPendingChange;
    private String ownerId;
    private LocalDateTime effectiveFrom;
    private LocalDateTime effectiveTo;
    private String authorId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime publishedAt;
}
