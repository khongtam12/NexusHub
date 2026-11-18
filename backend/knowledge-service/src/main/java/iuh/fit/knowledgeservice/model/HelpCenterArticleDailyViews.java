package iuh.fit.knowledgeservice.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;

/** Lượt xem một bài Help Center trong một ngày (UTC). Ghi bởi HelpCenterViewCounter. */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "help_center_article_daily_views",
        uniqueConstraints = @UniqueConstraint(name = "uq_hc_daily_views_content_date",
                columnNames = {"content_id", "stat_date"}),
        indexes = @Index(name = "idx_hc_daily_views_tenant_date", columnList = "tenant_id, stat_date"))
public class HelpCenterArticleDailyViews {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "content_id", nullable = false)
    private String contentId;

    @Column(name = "stat_date", nullable = false)
    private LocalDate statDate;

    @Column(name = "view_count", nullable = false)
    private Long viewCount;
}
