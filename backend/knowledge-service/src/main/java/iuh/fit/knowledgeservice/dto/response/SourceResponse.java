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
    // Giai đoạn G1 -- tên field khớp KnowledgeSource, MapStruct tự map.
    private boolean autoPublish;
    private boolean defaultFinEnabled;
    private boolean defaultCopilotEnabled;
    // Giai đoạn H1 -- nextSyncAt trả về để UI hiện "lần sync kế tiếp lúc ..."
    // mà không phải tự tính lại từ lastSyncedAt + interval (tính lại sẽ SAI:
    // mốc đầu tiên được rải ngẫu nhiên trong khoảng interval, xem
    // KnowledgeSourceService.applyAutoSyncSettings()).
    private boolean autoSyncEnabled;
    private Integer syncIntervalMinutes;
    private LocalDateTime nextSyncAt;
    // Giai đoạn G0.3 (§DEC-1) -- badge "N trang đã thay đổi trên nguồn" ở
    // trang chi tiết nguồn (E6). Set tay ở KnowledgeSourceService.listSources()
    // (MapStruct không tự tính được -- cần query riêng qua contentRepository).
    private long pendingChangeCount;
}
