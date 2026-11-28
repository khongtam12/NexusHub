package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.AuthorityLevel;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.Visibility;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class HelpCenterSearchRepositoryTest {
    private static final String TENANT = "tenant-search";

    @Autowired
    private KnowledgeContentRepository repository;

    private KnowledgeContent save(String title, String body, ContentType type, ContentStatus status,
            boolean helpcenter, String tenant, LocalDateTime publishedAt) {
        return repository.save(KnowledgeContent.builder()
                .tenantId(tenant)
                .type(type)
                .title(title)
                .body(body)
                .status(status)
                .visibility(Visibility.fromContentType(type))
                .authorityLevel(AuthorityLevel.FAQ)
                .helpcenterEnabled(helpcenter)
                .effectiveFrom(LocalDateTime.of(2026, 1, 1, 0, 0))
                .publishedAt(publishedAt)
                .authorId("author-1")
                .build());
    }

    private KnowledgeContent saveLive(String title, String body, LocalDateTime publishedAt) {
        return save(title, body, ContentType.PUBLIC_ARTICLE, ContentStatus.PUBLISHED, true, TENANT, publishedAt);
    }

    private List<String> search(String pattern) {
        return repository.searchPublicHelpCenter(TENANT, pattern, PageRequest.of(0, 50)).stream()
                .map(KnowledgeContent::getTitle)
                .toList();
    }

    @Test
    void matchesTitleOrBody_caseInsensitive_titleMatchesFirst() {
        LocalDateTime t = LocalDateTime.of(2026, 5, 1, 0, 0);
        saveLive("Reset your password", "Go to settings.", t);
        saveLive("Account security", "You can reset the PASSWORD from the profile page.", t.plusDays(1));
        saveLive("Billing", "Invoices are monthly.", t.plusDays(2));

        assertEquals(List.of("Reset your password", "Account security"), search("%password%"));
    }

    @Test
    void onlyLiveHelpCenterArticlesOfTheTenant() {
        LocalDateTime t = LocalDateTime.of(2026, 5, 1, 0, 0);
        saveLive("Refund policy", "refund", t);
        save("Refund draft", "refund", ContentType.PUBLIC_ARTICLE, ContentStatus.DRAFT, true, TENANT, null);
        save("Refund hidden", "refund", ContentType.PUBLIC_ARTICLE, ContentStatus.PUBLISHED, false, TENANT, t);
        save("Refund internal", "refund", ContentType.INTERNAL_ARTICLE, ContentStatus.PUBLISHED, true, TENANT, t);
        save("Refund other tenant", "refund", ContentType.PUBLIC_ARTICLE, ContentStatus.PUBLISHED, true,
                "other-tenant", t);

        assertEquals(List.of("Refund policy"), search("%refund%"));
    }

    @Test
    void escapedWildcardsMatchLiterally() {
        LocalDateTime t = LocalDateTime.of(2026, 5, 1, 0, 0);
        saveLive("Discount 100% off", "promo", t);
        saveLive("Discount 1000 off", "promo", t);

        assertEquals(List.of("Discount 100% off"), search("%100\\%%"));
    }

    @Test
    void sameKindOfMatchOrderedByNewestPublished() {
        LocalDateTime t = LocalDateTime.of(2026, 5, 1, 0, 0);
        saveLive("Shipping times", "x", t);
        saveLive("Shipping costs", "x", t.plusDays(3));

        assertEquals(List.of("Shipping costs", "Shipping times"), search("%shipping%"));
    }

    @Test
    void accentsAreIgnoredInBothDirections() {
        LocalDateTime t = LocalDateTime.of(2026, 5, 1, 0, 0);
        saveLive("Hoàn tiền đơn hàng", "Chính sách.", t);
        saveLive("Refund guide", "Yêu cầu hoan tien trong 7 ngày.", t.plusDays(1));
        saveLive("Đăng ký tài khoản", "Hướng dẫn.", t.plusDays(2));

        assertEquals(List.of("Hoàn tiền đơn hàng", "Refund guide"), search("%hoan tien%"));
        assertEquals(List.of("Đăng ký tài khoản"), search("%dang ky%"));
    }
}
