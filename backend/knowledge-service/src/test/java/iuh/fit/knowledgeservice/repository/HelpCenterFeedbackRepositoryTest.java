package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.HelpCenterArticleFeedback;
import iuh.fit.knowledgeservice.model.HelpCenterFeedbackReason;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class HelpCenterFeedbackRepositoryTest {
    private static final String TENANT = "tenant-feedback";
    private static final LocalDateTime SINCE = LocalDateTime.of(2026, 11, 1, 0, 0);

    @Autowired
    private HelpCenterArticleFeedbackRepository repository;

    private void save(String tenant, String contentId, String visitor, boolean helpful,
            HelpCenterFeedbackReason reason, String comment, LocalDateTime at) {
        repository.save(HelpCenterArticleFeedback.builder()
                .tenantId(tenant)
                .contentId(contentId)
                .visitorId(visitor)
                .helpful(helpful)
                .reason(reason)
                .comment(comment)
                .createdAt(at)
                .updatedAt(at)
                .build());
    }

    @Test
    void countsNotHelpfulVotesByReasonInRange() {
        LocalDateTime inRange = SINCE.plusDays(2);
        save(TENANT, "c1", "visitor-01", false, HelpCenterFeedbackReason.OUTDATED, null, inRange);
        save(TENANT, "c1", "visitor-02", false, HelpCenterFeedbackReason.OUTDATED, "Old screenshots", inRange);
        save(TENANT, "c1", "visitor-03", false, null, null, inRange);
        save(TENANT, "c1", "visitor-04", true, null, null, inRange);
        save(TENANT, "c1", "visitor-05", false, HelpCenterFeedbackReason.UNCLEAR, null, SINCE.minusDays(1));
        save(TENANT, "c2", "visitor-06", false, HelpCenterFeedbackReason.UNCLEAR, null, inRange);
        save("other-tenant", "c1", "visitor-07", false, HelpCenterFeedbackReason.UNCLEAR, null, inRange);

        Map<HelpCenterFeedbackReason, Long> counts = new HashMap<>();
        repository.countNotHelpfulByReason(TENANT, "c1", SINCE)
                .forEach(row -> counts.put(row.getReason(), row.getTotal()));

        assertEquals(2L, counts.get(HelpCenterFeedbackReason.OUTDATED));
        assertEquals(1L, counts.get(null));
        assertEquals(2, counts.size());
    }

    @Test
    void returnsNewestCommentsFirstForTheArticleOnly() {
        save(TENANT, "c1", "visitor-11", false, HelpCenterFeedbackReason.MISSING_INFO, "First", SINCE.plusDays(1));
        save(TENANT, "c1", "visitor-12", false, HelpCenterFeedbackReason.OTHER, "Second", SINCE.plusDays(3));
        save(TENANT, "c1", "visitor-13", false, HelpCenterFeedbackReason.OUTDATED, null, SINCE.plusDays(4));
        save(TENANT, "c1", "visitor-14", false, null, "Too old", SINCE.minusDays(2));
        save(TENANT, "c2", "visitor-15", false, null, "Other article", SINCE.plusDays(2));
        save("other-tenant", "c1", "visitor-16", false, null, "Other tenant", SINCE.plusDays(2));

        List<String> comments = repository.findNotHelpfulComments(TENANT, "c1", SINCE, PageRequest.of(0, 50))
                .stream().map(HelpCenterArticleFeedback::getComment).toList();

        assertEquals(List.of("Second", "First"), comments);
    }
}
