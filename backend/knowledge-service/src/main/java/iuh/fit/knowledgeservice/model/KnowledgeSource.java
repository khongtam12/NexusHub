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
        // Giai đoạn H2 -- SourceSyncScheduler quét mỗi 60s trên TOÀN hệ
        // thống (không lọc tenant), gần như luôn trả 0 dòng. Không có index
        // thì đó là một seq scan bảng nguồn mỗi phút, mãi mãi.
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

    // Giai đoạn G1 (knowledge-w1-master-execution-plan-v1.0.md, §DEC-1) --
    // mặc định false cả ba, để tạo/nâng cấp source không đổi hành vi cũ
    // (crawl vẫn ra DRAFT chờ duyệt tay) trừ khi người dùng tự bật.
    // autoPublish bật thì SourceContentUpserter mới cho phép: (1) content
    // mới tạo ra PUBLISHED thẳng thay vì DRAFT, (2) trang đã PUBLISHED được
    // ghi đè khi site nguồn đổi (luật G2) thay vì SKIPPED_ALREADY_PUBLISHED.
    @Column(name = "auto_publish", nullable = false)
    @Builder.Default
    private boolean autoPublish = false;

    // Chỉ đọc lúc TẠO MỚI content (nhánh CREATED của upsertPage) -- không
    // áp dụng khi ghi đè bản đã PUBLISHED, vì đó là lúc người dùng có thể đã
    // tự đổi finEnabled/copilotEnabled tay và G không được âm thầm ghi đè
    // lựa chọn đó (updateContent() ở nhánh ghi đè cố ý không đụng 2 field
    // này -- xem SourceContentUpserter.upsertPage()).
    @Column(name = "default_fin_enabled", nullable = false)
    @Builder.Default
    private boolean defaultFinEnabled = false;

    @Column(name = "default_copilot_enabled", nullable = false)
    @Builder.Default
    private boolean defaultCopilotEnabled = false;

    // Giai đoạn H1 (knowledge-w1-master-execution-plan-v1.0.md §H) -- lịch
    // tự sync. Mặc định tắt: bật auto-sync là hành động có chi phí thật (đi
    // ra Internet định kỳ, có thể tốn embedding) nên phải do người dùng chủ
    // động bật, không bao giờ bật sẵn khi nâng cấp.
    @Column(name = "auto_sync_enabled", nullable = false)
    @Builder.Default
    private boolean autoSyncEnabled = false;

    // Nullable: chỉ có nghĩa khi autoSyncEnabled=true. Gợi ý UI 60/360/1440/
    // 10080 (giờ/6 giờ/ngày/tuần); ràng buộc thật ở
    // KnowledgeSourceService.MIN_SYNC_INTERVAL_MINUTES.
    @Column(name = "sync_interval_minutes")
    private Integer syncIntervalMinutes;

    // Mốc lần sync tự động kế tiếp. Cũng chính là chỗ CLAIM giữa nhiều
    // instance: SourceSyncScheduler đẩy field này lên bằng một UPDATE có
    // điều kiện (xem KnowledgeSourceRepository.claimForAutoSync) -- 0 dòng
    // nghĩa là instance khác đã giành, bỏ qua im lặng.
    @Column(name = "next_sync_at")
    private LocalDateTime nextSyncAt;

    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
