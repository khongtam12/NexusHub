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
        @Index(name = "idx_ksource_tenant", columnList = "tenant_id"),

        @Index(name = "idx_ksource_next_sync", columnList = "next_sync_at")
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


    @Column(nullable = false, columnDefinition = "TEXT")
    private String config;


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


    @Column(name = "folder_id")
    private String folderId;


    @Column(name = "last_content_id")
    private String lastContentId;


    @Column(name = "auto_publish", nullable = false)
    @Builder.Default
    private boolean autoPublish = false;


    @Column(name = "default_fin_enabled", nullable = false)
    @Builder.Default
    private boolean defaultFinEnabled = false;

    @Column(name = "default_copilot_enabled", nullable = false)
    @Builder.Default
    private boolean defaultCopilotEnabled = false;


    @Column(name = "auto_sync_enabled", nullable = false)
    @Builder.Default
    private boolean autoSyncEnabled = false;


    @Column(name = "sync_interval_minutes")
    private Integer syncIntervalMinutes;


    @Column(name = "next_sync_at")
    private LocalDateTime nextSyncAt;

    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
