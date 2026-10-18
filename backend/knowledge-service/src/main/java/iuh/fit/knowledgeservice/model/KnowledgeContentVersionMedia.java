package iuh.fit.knowledgeservice.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** Immutable media snapshot belonging to a published content version. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "knowledge_content_version_media", uniqueConstraints = {
        @UniqueConstraint(name = "uq_kcontentver_media", columnNames = {"version_id", "asset_id"})
}, indexes = {
        @Index(name = "idx_kcontentver_media_version", columnList = "version_id"),
        @Index(name = "idx_kcontentver_media_asset", columnList = "asset_id")
})
public class KnowledgeContentVersionMedia {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "version_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_kcontentver_media_version"))
    private KnowledgeContentVersion version;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "asset_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_kcontentver_media_asset"))
    private MediaAsset asset;

    @Column(name = "page_number")
    private Integer pageNumber;

    @Column(name = "display_order")
    private Integer displayOrder;

    @Column(name = "source_locator", columnDefinition = "TEXT")
    private String sourceLocator;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }
}
