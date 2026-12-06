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
@Table(name = "help_center_article_feedback",
        uniqueConstraints = @UniqueConstraint(name = "uq_hc_feedback_content_visitor",
                columnNames = {"content_id", "visitor_id"}),
        indexes = @Index(name = "idx_hc_feedback_tenant_updated", columnList = "tenant_id, updated_at"))
public class HelpCenterArticleFeedback {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "content_id", nullable = false)
    private String contentId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "content_id", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_hc_feedback_content"))
    private KnowledgeContent content;

    @Column(name = "visitor_id", nullable = false, length = 64)
    private String visitorId;

    @Column(nullable = false)
    private Boolean helpful;

    @Enumerated(EnumType.STRING)
    @Column(length = 32)
    private HelpCenterFeedbackReason reason;

    @Column(length = 500)
    private String comment;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
