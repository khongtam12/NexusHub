package iuh.fit.knowledgeservice.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

// Epic 6 -- Reserved tới khi Epic 1 xong. config gộp JSON thay vì chi tiết
// hoá thành cột riêng -- cùng lý do ai-service đã áp dụng cho
// ToolConnector.mapping_config (schema-v0.1.md §3.3 của ai-service: "0 dữ
// liệu tới v0.2 -- chi tiết hoá sớm dễ sai hình dạng"). Secret không bao giờ
// lưu thô trong config -- xem knowledge-schema-v0.1.md §4.1.
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "knowledge_sources", indexes = {
        @Index(name = "idx_ksource_tenant", columnList = "tenant_id")
})
public class KnowledgeSource {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "connector_kind", nullable = false)
    private ConnectorKind connectorKind;

    @Column(nullable = false)
    private String name;

    // KHÔNG @Lob -- xem ghi chú ở KnowledgeContent.body.
    @Column(nullable = false, columnDefinition = "TEXT")
    private String config;

    // Epic 6 (knowledge-epic6-external-sync-plan-v0.1.md §7) -- loại content
    // sẽ tạo ra lúc sync, không đổi được sau (đúng quy tắc chung của
    // KnowledgeContent.type). Không nhét vào `config` vì đây là metadata áp
    // dụng như nhau cho mọi connector_kind, không phải cấu hình riêng từng
    // connector.
    @Enumerated(EnumType.STRING)
    @Column(name = "content_type", nullable = false)
    @Builder.Default
    private ContentType contentType = ContentType.PUBLIC_ARTICLE;

    @Enumerated(EnumType.STRING)
    @Column(name = "sync_status", nullable = false)
    @Builder.Default
    private SourceSyncStatus syncStatus = SourceSyncStatus.UNVERIFIED;

    @Column(name = "last_synced_at")
    private LocalDateTime lastSyncedAt;

    @Column(name = "last_error")
    private String lastError;

    // F7 (knowledge-f7-source-folder-assignment-plan-v0.1.md §1) -- folder
    // đích cho content sinh ra lúc sync LẦN ĐẦU (KnowledgeSourceService
    // .upsertContent() chỉ đọc field này ở nhánh tạo mới, không ghi đè folder
    // ở các lần sync sau -- tôn trọng nếu người dùng đã move tay).
    @Column(name = "folder_id")
    private String folderId;

    // Liên kết thường trực source -> content sinh ra, để UI (Manage sources)
    // có link cố định thay vì chỉ có banner tạm sau khi sync.
    @Column(name = "last_content_id")
    private String lastContentId;

    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
