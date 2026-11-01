package iuh.fit.knowledgeservice.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

// Ghi 1 dòng mỗi lần status chuyển sang PUBLISHED -- không ghi mỗi lần lưu
// draft (knowledge-schema-v0.1.md §2.3, quyết định #4 của knowledge-feature-plan-v0.1.md).
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "knowledge_content_versions", indexes = {
        @Index(name = "idx_kcontentver_content", columnList = "content_id")
})
public class KnowledgeContentVersion {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "content_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_kcontent_version_content"))
    private KnowledgeContent content;

    @Column(name = "title_snapshot", nullable = false)
    private String titleSnapshot;

    // KHÔNG @Lob -- xem ghi chú ở KnowledgeContent.body.
    @Column(name = "body_snapshot", nullable = false, columnDefinition = "TEXT")
    private String bodySnapshot;

    @Enumerated(EnumType.STRING)
    @Column(name = "status_snapshot", nullable = false)
    private ContentStatus statusSnapshot;

    // B0.6 -- KHÔNG nullable=false: cột mới thêm vào bảng đã có dữ liệu thật
    // (mọi version cũ trước B0). ddl-auto=update sinh ALTER TABLE ADD COLUMN
    // không kèm DEFAULT -- nếu ép NOT NULL, migrate sẽ lỗi ngay trên dữ liệu
    // cũ (đúng lớp lỗi enum+ddl-auto đã ghi ở knowledge-schema-v0.1.md §6b).
    // Version cũ đọc lại có triggerType=null, mapper/FE tự coi là PUBLISH
    // (hành vi duy nhất tồn tại trước B0).
    @Enumerated(EnumType.STRING)
    @Column(name = "trigger_type")
    @Builder.Default
    private VersionTrigger triggerType = VersionTrigger.PUBLISH;

    @Column(name = "edited_by", nullable = false)
    private String editedBy;

    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
