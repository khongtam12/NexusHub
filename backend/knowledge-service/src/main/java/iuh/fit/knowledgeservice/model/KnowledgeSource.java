package iuh.fit.knowledgeservice.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.Locale;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "knowledge_sources", indexes = {
        @Index(name = "idx_ksource_tenant", columnList = "tenant_id"),
        @Index(name = "idx_ksource_next_sync", columnList = "next_sync_at"),
        @Index(name = "idx_ksource_tenant_last_synced", columnList = "tenant_id,last_synced_at,id"),
        @Index(name = "idx_ksource_tenant_status", columnList = "tenant_id,sync_status")
}, uniqueConstraints = {
        @UniqueConstraint(
                name = "uq_ksource_tenant_kind_normalized_name",
                columnNames = {"tenant_id", "connector_kind", "normalized_name"})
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

    @Column(name = "normalized_name", nullable = false, length = 320)
    private String normalizedName;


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

    @Column(name = "public_error_code", length = 64)
    private String publicErrorCode;

    @Column(name = "internal_diagnostic", columnDefinition = "TEXT")
    private String internalDiagnostic;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "folder_id",
            foreignKey = @ForeignKey(name = "fk_ksource_folder"))
    private KnowledgeFolder folder;

    @Column(name = "last_content_id")
    private String lastContentId;

    @Builder.Default
    @Column(name = "source_size_bytes", nullable = false)
    private long sourceSizeBytes = 0L;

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
        if (this.normalizedName == null) {
            this.normalizedName = normalizeName(this.name);
        }
    }

    public static String normalizeName(String value) {
        if (value == null) {
            return "";
        }
        return value.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
