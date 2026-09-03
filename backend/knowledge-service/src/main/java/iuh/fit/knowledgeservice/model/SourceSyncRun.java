package iuh.fit.knowledgeservice.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

// Giai đoạn D5 (knowledge-w1-master-execution-plan-v1.0.md, §4.5 v0.1) --
// 1 dòng cho mỗi lần sync, để UI kể lại được "chuyện gì đã xảy ra" thay vì
// chỉ có 1 trạng thái tổng ở KnowledgeSource. Cũng là nơi chống chạy chồng:
// claim bằng UPDATE ... WHERE status='PENDING' (SourceSyncRunRepository).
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

    @Column(name = "source_id", nullable = false)
    private String sourceId;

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

    // Trang không đổi so với lần sync trước (external_hash khớp) -- nhánh
    // khiến auto-sync khả thi về chi phí embedding (§4.4 v0.1).
    @Column(name = "pages_unchanged", nullable = false)
    @Builder.Default
    private int pagesUnchanged = 0;

    // Bỏ qua có chủ đích: robots.txt cấm, không khớp include/exclude, hoặc
    // content đã PUBLISHED nên không tự ghi đè. KHÔNG phải lỗi.
    @Column(name = "pages_skipped", nullable = false)
    @Builder.Default
    private int pagesSkipped = 0;

    // Giai đoạn G0 (knowledge-w1-master-execution-plan-v1.0.md §DEC-1, G0.1)
    // -- tập con CỦA pagesSkipped: trang đã đổi thật trên site nhưng bị bỏ
    // qua chỉ vì content đang PUBLISHED (không tự ghi đè khi autoPublish=
    // false). Tách riêng vì pagesSkipped gộp cả robots.txt/include-exclude,
    // không cho biết bao nhiêu trong số đó là "đáng lẽ nên cập nhật".
    @Column(name = "pages_changed_but_skipped", nullable = false)
    @Builder.Default
    private int pagesChangedButSkipped = 0;

    @Column(name = "pages_failed", nullable = false)
    @Builder.Default
    private int pagesFailed = 0;

    // Trang có trong DB nhưng lần crawl này không thấy nữa. Chỉ báo cáo;
    // chỉ archive thật khi config bật pruneMissing (§3 quyết định #7 v0.1).
    @Column(name = "pages_missing", nullable = false)
    @Builder.Default
    private int pagesMissing = 0;

    @Column(name = "started_at")
    private LocalDateTime startedAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @Column(name = "last_error", columnDefinition = "TEXT")
    private String lastError;

    // userId của người bấm Sync, hoặc "SCHEDULER" (Giai đoạn H).
    @Column(name = "triggered_by", nullable = false)
    private String triggeredBy;

    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
