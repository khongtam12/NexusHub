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
@Table(name = "knowledge_contents", indexes = {
        @Index(name = "idx_kcontent_tenant_status", columnList = "tenant_id, status"),
        @Index(name = "idx_kcontent_tenant_folder", columnList = "tenant_id, folder_id"),
        @Index(name = "idx_kcontent_tenant_type_status", columnList = "tenant_id, type, status")
})
public class KnowledgeContent {
    // Chính là "source_ref" mà KBDocument bên ai-service sẽ trỏ tới
    // (knowledge-feature-plan-v0.1.md §8).
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "folder_id")
    private String folderId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ContentType type;

    @Column(nullable = false)
    private String title;

    // KHÔNG @Lob: trên String, Hibernate map @Lob sang kiểu "oid" (Large
    // Object) của Postgres, bắt buộc đọc trong transaction thật (auto-commit
    // sẽ lỗi "Large Objects may not be used in auto-commit mode") -- phát
    // hiện lúc test thật Epic 1.5 (2026-08-20). Postgres TEXT không giới hạn
    // kích thước, dùng thẳng, không cần LOB streaming cho nội dung bài viết.
    @Column(nullable = false, columnDefinition = "TEXT")
    private String body;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private ContentStatus status = ContentStatus.DRAFT;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Visibility visibility;

    @Enumerated(EnumType.STRING)
    @Column(name = "authority_level", nullable = false)
    private AuthorityLevel authorityLevel;

    // Chỉ cờ có tác dụng thật ở P1 -- bật thì Epic 2 mới đồng bộ sang ai-service.
    @Column(name = "fin_enabled", nullable = false)
    @Builder.Default
    private boolean finEnabled = false;

    // Dormant tới Epic 5.1 (Copilot suggest API).
    @Column(name = "copilot_enabled", nullable = false)
    @Builder.Default
    private boolean copilotEnabled = false;

    // Dormant tới Epic 5.2/5.3 (Help Center).
    @Column(name = "helpcenter_enabled", nullable = false)
    @Builder.Default
    private boolean helpcenterEnabled = false;

    // knowledge-helpcenter-ui-polish-plan-v0.1.md §4 D24/D25 -- "ai đang cho
    // bài này hiển thị trên Help Center, từ lúc nào". CỐ Ý không phải nhật ký
    // lịch sử: tắt cờ thì cả 2 về null (muốn lịch sử thì đã có
    // KnowledgeContentVersion). Đóng dấu tại ĐÚNG MỘT CHỖ --
    // KnowledgeContentService.updateContent(); bulk đã đi qua hàm đó.
    //
    // Cả 2 cột nullable nên ddl-auto=update thêm được an toàn trên bảng đã có
    // dữ liệu. Bài bật Help Center TỪ TRƯỚC thay đổi này sẽ có null ở đây --
    // UI phải hiện "—", KHÔNG được vì thế mà ẩn bài đi.
    @Column(name = "helpcenter_enabled_by")
    private String helpcenterEnabledBy;

    @Column(name = "helpcenter_enabled_at")
    private LocalDateTime helpcenterEnabledAt;

    @Column(nullable = false)
    @Builder.Default
    private String locale = "vi";

    @Column(name = "translation_group_id")
    private String translationGroupId;

    @Enumerated(EnumType.STRING)
    @Column(name = "review_status", nullable = false)
    @Builder.Default
    private ReviewStatus reviewStatus = ReviewStatus.NONE;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private ContentSource source = ContentSource.MANUAL;

    @Column(name = "source_id")
    private String sourceId;

    // Giai đoạn D1 (knowledge-w1-master-execution-plan-v1.0.md, §4.1 v0.1) --
    // 1 source -> N content: khoá nghiệp vụ của 1 content sinh ra từ source là
    // (tenant_id, source_id, external_ref). URL trang gốc với WEBSITE_CRAWL,
    // fileUrl với PDF_UPLOAD. NULL = content viết tay (không thuộc source nào),
    // hoặc content import từ TRƯỚC W1 (xem luật backfill ở
    // SourceContentUpserter -- content cũ có external_ref NULL, lần sync đầu
    // sau nâng cấp phải gán vào chính nó chứ không tạo bản trùng).
    //
    // Unique index (tenant_id, source_id, external_ref) WHERE cả 2 NOT NULL
    // -- TẠO TAY bằng psql, KHÔNG giao Hibernate: ddl-auto=update không đáng
    // tin khi thêm ràng buộc lên bảng đã có dữ liệu (knowledge-schema-v0.1.md
    // §6b). Xem Phụ lục 1 của tài liệu kế hoạch.
    @Column(name = "external_ref")
    private String externalRef;

    // SHA-256 (hex, 64 ký tự) của body đã trích. So hash để bỏ qua trang
    // không đổi giữa 2 lần sync -- đây là thứ khiến auto-sync (Giai đoạn H)
    // khả thi về chi phí embedding, không phải tối ưu sớm (§4.4 v0.1).
    @Column(name = "external_hash", length = 64)
    private String externalHash;

    // Giai đoạn G0 (knowledge-w1-master-execution-plan-v1.0.md §DEC-1, G0.2)
    // -- hash MỚI NHẤT thấy được trên site nguồn khi content đã PUBLISHED nên
    // sync không tự ghi đè (SourceContentUpserter.PageOutcome
    // .SKIPPED_ALREADY_PUBLISHED). null = không lệch với site. Không đụng gì
    // tới externalHash/body -- chỉ để UI báo "trang đã đổi trên nguồn".
    @Column(name = "pending_hash", length = 64)
    private String pendingHash;

    @Column(name = "owner_id")
    private String ownerId;

    @Column(name = "effective_from", nullable = false)
    private LocalDateTime effectiveFrom;

    @Column(name = "effective_to")
    private LocalDateTime effectiveTo;

    @Column(name = "author_id", nullable = false)
    private String authorId;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        this.createdAt = now;
        this.updatedAt = now;
        if (this.effectiveFrom == null) {
            this.effectiveFrom = now;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
