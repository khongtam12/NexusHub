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
@Table(name = "knowledge_folders", indexes = {
        @Index(name = "idx_kfolder_tenant_parent", columnList = "tenant_id, parent_id")
})
public class KnowledgeFolder {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id",
            foreignKey = @ForeignKey(name = "fk_kfolder_parent"))
    private KnowledgeFolder parent;

    @Column(nullable = false)
    private String name;

    /** One line shown under the collection name on the Help Center. */
    @Column(length = 200)
    private String description;

    /** Help Center icon key, mapped to an icon by the web app. */
    @Column(length = 40)
    private String icon;

    @Column(name = "sort_order", nullable = false)
    @Builder.Default
    private Integer sortOrder = 0;

    // Tính tại thời điểm tạo/di chuyển, root = 0. Ràng buộc depth <= 10
    // Folder tối đa 10 sub-folder được
    // validate ở KnowledgeFolderService, không phải CHECK constraint DB --
    // cần trả lỗi rõ ràng ở tầng API, không phải lỗi SQL thô.
    @Column(nullable = false)
    @Builder.Default
    private Integer depth = 0;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
