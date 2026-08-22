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
