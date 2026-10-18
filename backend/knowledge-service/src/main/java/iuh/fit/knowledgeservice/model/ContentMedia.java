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
@Table(name = "content_media", uniqueConstraints = {
        @UniqueConstraint(name = "uq_content_media", columnNames = {"content_id", "asset_id"})
}, indexes = {
        @Index(name = "idx_content_media_content", columnList = "content_id"),
        @Index(name = "idx_content_media_asset", columnList = "asset_id")
})
public class ContentMedia {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "content_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_content_media_content"))
    private KnowledgeContent content;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "asset_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_content_media_asset"))
    private MediaAsset asset;

    /**
     * Location metadata belongs to this link rather than MediaAsset: the same
     * binary can legitimately occur on a different page in another document.
     */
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
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
    }
}
