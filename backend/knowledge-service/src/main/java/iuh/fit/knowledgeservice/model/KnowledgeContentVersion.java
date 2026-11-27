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
@Table(name = "knowledge_content_versions", indexes = {
        @Index(name = "idx_kcontentver_content", columnList = "content_id")
})
public class KnowledgeContentVersion {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "content_id", nullable = false, foreignKey = @ForeignKey(name = "fk_kcontent_version_content"))
    private KnowledgeContent content;

    @Column(name = "title_snapshot", nullable = false)
    private String titleSnapshot;

    // KHÔNG @Lob -- xem ghi chú ở KnowledgeContent.body.
    @Column(name = "body_snapshot", nullable = false, columnDefinition = "TEXT")
    private String bodySnapshot;

    @Enumerated(EnumType.STRING)
    @Column(name = "status_snapshot", nullable = false)
    private ContentStatus statusSnapshot;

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
