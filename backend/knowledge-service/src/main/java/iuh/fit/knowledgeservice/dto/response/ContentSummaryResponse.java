package iuh.fit.knowledgeservice.dto.response;

import iuh.fit.knowledgeservice.model.*;
import lombok.*;

import java.time.LocalDateTime;

// Giai đoạn C1 (knowledge-w1-master-execution-plan-v1.0.md) -- ĐÚNG
// ContentResponse trừ `body`. Dùng cho listContent()/searchContent(): bảng
// "All content" 20 dòng trước đây kéo về cả 20 body, payload nặng vô ích với
// content trích từ PDF/website (§2.2 mục 3 của
// knowledge-w1-web-connector-and-remediation-plan-v0.1.md). getContent() (1
// bài) vẫn trả ContentResponse đầy đủ.
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ContentSummaryResponse {
    private String id;
    private String tenantId;
    private String folderId;
    private ContentType type;
    private String title;
    private ContentStatus status;
    private Visibility visibility;
    private AuthorityLevel authorityLevel;
    private boolean finEnabled;
    private boolean copilotEnabled;
    private boolean helpcenterEnabled;
    // knowledge-helpcenter-ui-polish-plan-v0.1.md §4 D24/D38 -- nguồn dữ liệu
    // cho khối "Live articles" ở trang admin Help Center. null với bài bật cờ
    // từ trước thay đổi này.
    private String helpcenterEnabledBy;
    private LocalDateTime helpcenterEnabledAt;
    private String locale;
    private String translationGroupId;
    private ReviewStatus reviewStatus;
    private ContentSource source;
    private String sourceId;
    // Giai đoạn B6 (knowledge-b6-source-origin-ui-plan-v0.1.md, D1) -- loại
    // connector của nguồn tạo ra content này (null nếu source=MANUAL, tức
    // không qua KnowledgeSource nào). KHÔNG map trực tiếp từ
    // KnowledgeContent (không có quan hệ JPA sang KnowledgeSource, chỉ có
    // sourceId dạng chuỗi) -- KnowledgeContentService tự điền sau khi
    // MapStruct map xong, bằng 1 lượt tra cứu gộp theo sourceId (xem
    // searchContent()), không phải N+1 query.
    private ConnectorKind connectorKind;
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
