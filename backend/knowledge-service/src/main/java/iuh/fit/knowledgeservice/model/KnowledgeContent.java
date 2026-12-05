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

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "folder_id", foreignKey = @ForeignKey(name = "fk_kcontent_folder"))
    private KnowledgeFolder folder;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ContentType type;

    @Column(nullable = false)
    private String title;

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

    @Column(name = "fin_enabled", nullable = false)
    @Builder.Default
    private boolean finEnabled = false;

    @Column(name = "copilot_enabled", nullable = false)
    @Builder.Default
    private boolean copilotEnabled = false;

    @Column(name = "helpcenter_enabled", nullable = false)
    @Builder.Default
    private boolean helpcenterEnabled = false;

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

    @Column(name = "external_ref")
    private String externalRef;

    @Column(name = "external_hash", length = 64)
    private String externalHash;

    @Column(name = "pending_hash", length = 64)
    private String pendingHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "quality_flag", length = 32)
    private QualityReason qualityFlag;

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
