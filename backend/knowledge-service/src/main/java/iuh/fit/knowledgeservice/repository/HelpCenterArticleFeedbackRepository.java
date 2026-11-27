package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.HelpCenterArticleFeedback;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface HelpCenterArticleFeedbackRepository extends JpaRepository<HelpCenterArticleFeedback, String> {

    Optional<HelpCenterArticleFeedback> findByContentIdAndVisitorId(String contentId, String visitorId);

    @Modifying
    @Query("DELETE FROM HelpCenterArticleFeedback f WHERE f.contentId = :contentId")
    int deleteByContentId(@Param("contentId") String contentId);

    @Query("""
            SELECT f.contentId AS contentId,
                   SUM(CASE WHEN f.helpful = true THEN 1L ELSE 0L END) AS helpful,
                   SUM(CASE WHEN f.helpful = false THEN 1L ELSE 0L END) AS notHelpful
            FROM HelpCenterArticleFeedback f
            WHERE f.tenantId = :tenantId AND f.updatedAt >= :since
            GROUP BY f.contentId
            """)
    List<ContentFeedbackProjection> countByContent(@Param("tenantId") String tenantId,
            @Param("since") LocalDateTime since);

    interface ContentFeedbackProjection {
        String getContentId();

        Long getHelpful();

        Long getNotHelpful();
    }
}
