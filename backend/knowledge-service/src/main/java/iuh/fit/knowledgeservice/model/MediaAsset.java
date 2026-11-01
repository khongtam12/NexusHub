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
@Table(name = "media_assets", uniqueConstraints = {
        @UniqueConstraint(name = "uq_media_asset_tenant_sha256", columnNames = {"tenant_id", "sha256"})
})
public class MediaAsset {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(nullable = false, length = 64)
    private String sha256;

    @Column(name = "s3_key", nullable = false)
    private String s3Key;

    @Column(name = "public_url", nullable = false)
    private String publicUrl;

    @Column(name = "content_type", nullable = false)
    private String contentType;

    @Column(name = "byte_size", nullable = false)
    private long byteSize;

    @Column(name = "origin_url", columnDefinition = "TEXT")
    private String originUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "ocr_status", nullable = false)
    @Builder.Default
    private OcrStatus ocrStatus = OcrStatus.PENDING;

    @Column(name = "ocr_text", columnDefinition = "TEXT")
    private String ocrText;

    @Column(name = "ocr_confidence")
    private Double ocrConfidence;

    @Column(name = "ocr_language", length = 16)
    private String ocrLanguage;

    @Column(name = "ocr_error", length = 500)
    private String ocrError;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
    }
}
