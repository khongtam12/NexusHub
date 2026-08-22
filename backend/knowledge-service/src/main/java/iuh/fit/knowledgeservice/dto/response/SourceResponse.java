package iuh.fit.knowledgeservice.dto.response;

import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.SourceSyncStatus;
import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SourceResponse {
    private String id;
    private String tenantId;
    private ConnectorKind connectorKind;
    private String name;
    private String config;
    // Thiếu field này ở bản đầu -- MapStruct âm thầm bỏ qua field không có
    // bên đích (không lỗi biên dịch), phát hiện lúc audit (2026-08-20):
    // contentType đã lưu và dùng đúng lúc sync nhưng client không bao giờ
    // đọc lại được qua API.
    private ContentType contentType;
    private SourceSyncStatus syncStatus;
    private LocalDateTime lastSyncedAt;
    private String lastError;
    private LocalDateTime createdAt;
    // F7 (knowledge-f7-source-folder-assignment-plan-v0.1.md §1 mục 5).
    private String folderId;
    private String lastContentId;
}
