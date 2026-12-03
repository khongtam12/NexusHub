package iuh.fit.knowledgeservice.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "source_sync_runs", indexes = {
        @Index(name = "idx_syncrun_source_started", columnList = "source_id, started_at DESC"),
        @Index(name = "idx_syncrun_tenant", columnList = "tenant_id")
})
public class SourceSyncRun {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "source_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_source_sync_run_source"))
    private KnowledgeSource source;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private SourceSyncRunStatus status = SourceSyncRunStatus.PENDING;

    @Column(name = "pages_found", nullable = false)
    @Builder.Default
    private int pagesFound = 0;

    @Column(name = "pages_created", nullable = false)
    @Builder.Default
    private int pagesCreated = 0;

    @Column(name = "pages_updated", nullable = false)
    @Builder.Default
    private int pagesUpdated = 0;

    @Column(name = "pages_unchanged", nullable = false)
    @Builder.Default
    private int pagesUnchanged = 0;

    @Column(name = "pages_skipped", nullable = false)
    @Builder.Default
    private int pagesSkipped = 0;

    @Column(name = "pages_changed_but_skipped", nullable = false)
    @Builder.Default
    private int pagesChangedButSkipped = 0;

    @Column(name = "pages_failed", nullable = false)
    @Builder.Default
    private int pagesFailed = 0;

    @Column(name = "pages_missing", nullable = false)
    @Builder.Default
    private int pagesMissing = 0;

    @Column(name = "images_found", nullable = false, columnDefinition = "integer not null default 0")
    @Builder.Default
    private int imagesFound = 0;

    @Column(name = "images_mirrored", nullable = false, columnDefinition = "integer not null default 0")
    @Builder.Default
    private int imagesMirrored = 0;

    @Column(name = "images_skipped", nullable = false, columnDefinition = "integer not null default 0")
    @Builder.Default
    private int imagesSkipped = 0;

    @Column(name = "videos_skipped", nullable = false, columnDefinition = "integer not null default 0")
    @Builder.Default
    private int videosSkipped = 0;

    @Column(name = "pages_flagged", nullable = false, columnDefinition = "integer not null default 0")
    @Builder.Default
    private int pagesFlagged = 0;

    @Column(name = "skip_reasons", columnDefinition = "TEXT")
    private String skipReasons;

    @Column(name = "started_at")
    private LocalDateTime startedAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @Column(name = "last_error", columnDefinition = "TEXT")
    private String lastError;

    @Column(name = "public_error_code", length = 64)
    private String publicErrorCode;

    @Column(name = "internal_diagnostic", columnDefinition = "TEXT")
    private String internalDiagnostic;

    @Column(name = "triggered_by", nullable = false)
    private String triggeredBy;

    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
