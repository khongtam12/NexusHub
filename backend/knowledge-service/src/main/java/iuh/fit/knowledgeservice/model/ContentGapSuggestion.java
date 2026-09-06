package iuh.fit.knowledgeservice.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

// Epic 3 -- Reserved tới khi Epic 0.1 (persist Turn/Task/Citation ở
// ai-service) xong. Ghi bởi job offline (đọc design-criteria.md §9.2 của
// ai-service trước khi implement job đó), không phải người dùng nhập tay.
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "content_gap_suggestions", indexes = {
        @Index(name = "idx_gapsuggestion_tenant_status", columnList = "tenant_id, status")
})
public class ContentGapSuggestion {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "suggested_topic", nullable = false)
    private String suggestedTopic;

    // JSON array of string -- vài câu hỏi thật đại diện cho cụm này.
    // KHÔNG @Lob -- xem ghi chú ở KnowledgeContent.body.
    @Column(name = "sample_queries", nullable = false, columnDefinition = "TEXT")
    private String sampleQueries;

    // Đếm số lượt hỏi trượt thuộc cùng cụm -- job offline tính, không phải
    // người nhập tay.
    @Column(name = "impact_score", nullable = false)
    private Integer impactScore;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private GapSuggestionStatus status = GapSuggestionStatus.NEW;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "promoted_content_id",
            foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    private KnowledgeContent promotedContent;

    @Column(name = "detected_at")
    private LocalDateTime detectedAt;

    @PrePersist
    protected void onCreate() {
        this.detectedAt = LocalDateTime.now();
    }
}
