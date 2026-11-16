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


    @Column(name = "sample_queries", nullable = false, columnDefinition = "TEXT")
    private String sampleQueries;


    // Điểm 0–100 lúc ghi (chưa tính độ gần đây); điểm hiển thị tính lại khi đọc,
    // xem GapImpactScore.
    @Column(name = "impact_score", nullable = false)
    private Integer impactScore;

    // Tổng số câu hỏi đã gộp vào gợi ý (sample_queries chỉ giữ vài câu mẫu).
    @Column(name = "question_count", nullable = false)
    @Builder.Default
    private Integer questionCount = 1;

    @Column(name = "last_seen_at")
    private LocalDateTime lastSeenAt;

    // JSON array các conversation id gốc, (de)serialize ở KnowledgeGapSuggestionService.
    @Column(name = "conversation_ids", nullable = false, columnDefinition = "TEXT")
    @Builder.Default
    private String conversationIds = "[]";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private GapSuggestionStatus status = GapSuggestionStatus.NEW;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "promoted_content_id",
            foreignKey = @ForeignKey(name = "fk_gap_suggestion_promoted_content"))
    private KnowledgeContent promotedContent;

    @Column(name = "detected_at")
    private LocalDateTime detectedAt;

    @PrePersist
    protected void onCreate() {
        this.detectedAt = LocalDateTime.now();
        if (this.lastSeenAt == null) {
            this.lastSeenAt = this.detectedAt;
        }
    }
}
