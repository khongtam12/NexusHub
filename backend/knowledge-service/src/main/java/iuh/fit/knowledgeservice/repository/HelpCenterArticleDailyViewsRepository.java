package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.HelpCenterArticleDailyViews;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface HelpCenterArticleDailyViewsRepository extends JpaRepository<HelpCenterArticleDailyViews, String> {

    /** Cộng dồn lượt xem vào dòng của ngày; nhiều instance ghi cùng lúc vẫn đúng nhờ ON CONFLICT. */
    @Modifying
    @Query(value = """
            INSERT INTO help_center_article_daily_views (id, tenant_id, content_id, stat_date, view_count)
            VALUES (CAST(gen_random_uuid() AS VARCHAR), :tenantId, :contentId, :statDate, :delta)
            ON CONFLICT (content_id, stat_date)
            DO UPDATE SET view_count = help_center_article_daily_views.view_count + EXCLUDED.view_count
            """, nativeQuery = true)
    int addViews(@Param("tenantId") String tenantId, @Param("contentId") String contentId,
            @Param("statDate") LocalDate statDate, @Param("delta") long delta);

    @Query("""
            SELECT v.contentId AS contentId, SUM(v.viewCount) AS views
            FROM HelpCenterArticleDailyViews v
            WHERE v.tenantId = :tenantId AND v.statDate >= :since
            GROUP BY v.contentId
            """)
    List<ContentViewsProjection> sumViewsByContent(@Param("tenantId") String tenantId,
            @Param("since") LocalDate since);

    interface ContentViewsProjection {
        String getContentId();

        Long getViews();
    }
}
