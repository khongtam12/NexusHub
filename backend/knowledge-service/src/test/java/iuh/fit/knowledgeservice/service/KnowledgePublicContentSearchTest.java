package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.response.PublicContentResponse;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapper;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.repository.HelpCenterArticleDailyViewsRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeFolderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KnowledgePublicContentSearchTest {

    @Mock
    private KnowledgeContentRepository contentRepository;
    @Mock
    private KnowledgeFolderRepository folderRepository;
    @Mock
    private KnowledgeMapper mapper;
    @Mock
    private HelpCenterSettingsService helpCenterSettingsService;
    @Mock
    private TeammateDirectory teammateDirectory;
    @Mock
    private HelpCenterArticleDailyViewsRepository dailyViewsRepository;

    private KnowledgePublicContentService service() {
        return new KnowledgePublicContentService(contentRepository, folderRepository, mapper,
                helpCenterSettingsService, teammateDirectory, dailyViewsRepository);
    }

    @Test
    void shortOrBlankQuery_returnsEmptyWithoutQuerying() {
        assertTrue(service().searchPublicContent("t1", " a ").isEmpty());
        assertTrue(service().searchPublicContent("t1", "   ").isEmpty());
        verify(contentRepository, never()).searchPublicHelpCenter(anyString(), anyString(), any(Pageable.class));
        verifyNoInteractions(teammateDirectory);
    }

    @Test
    void searchPassesEscapedLowercasePatternAndAddsSnippet() {
        KnowledgeContent article = KnowledgeContent.builder()
                .id("c1").tenantId("t1").type(ContentType.PUBLIC_ARTICLE).status(ContentStatus.PUBLISHED)
                .title("Discounts").body("## Promo\n\nGet **50%** off with code SAVE.").build();
        when(contentRepository.searchPublicHelpCenter(eq("t1"), eq("%50\\%%"), any(Pageable.class)))
                .thenReturn(List.of(article));
        when(mapper.toPublicContentSummaryResponse(article))
                .thenReturn(PublicContentResponse.builder().id("c1").title("Discounts").build());
        when(teammateDirectory.forTenant("t1")).thenReturn(Map.of());

        List<PublicContentResponse> result = service().searchPublicContent("t1", "  50% ");

        assertEquals(1, result.size());
        assertEquals("Promo Get 50% off with code SAVE.", result.get(0).getSnippet());
    }

    @Test
    void normalizeQuery_trimsCollapsesLowercasesAndCaps() {
        assertEquals("reset password", KnowledgePublicContentService.normalizeQuery("  Reset \t PASSWORD "));
        assertEquals("", KnowledgePublicContentService.normalizeQuery(null));
        assertEquals(KnowledgePublicContentService.MAX_QUERY_LENGTH,
                KnowledgePublicContentService.normalizeQuery("x".repeat(500)).length());
    }

    @Test
    void escapeLike_escapesWildcardsAndBackslash() {
        assertEquals("a\\%b\\_c\\\\d", KnowledgePublicContentService.escapeLike("a%b_c\\d"));
    }

    @Test
    void snippet_stripsMarkdownAndCentersOnMatch() {
        String body = "Intro. ".repeat(30) + "See [the billing page](https://x.y/billing) to update your card.";
        String snippet = KnowledgePublicContentService.snippet(body, "billing page");

        assertNotNull(snippet);
        assertTrue(snippet.startsWith("…"));
        assertTrue(snippet.contains("See the billing page to update your card."));
        assertFalse(snippet.contains("https://"));
    }

    @Test
    void snippet_titleOnlyMatch_returnsBeginningOfBody() {
        assertEquals("Short body.", KnowledgePublicContentService.snippet("Short body.", "zzz"));
        assertNull(KnowledgePublicContentService.snippet("  ", "zzz"));
    }

    @Test
    void normalizeQuery_removesVietnameseAccents() {
        assertEquals("hoan tien", KnowledgePublicContentService.normalizeQuery("  Hoàn   Tiền "));
        assertEquals("dang ky tai khoan", KnowledgePublicContentService.normalizeQuery("Đăng ký tài khoản"));
    }

    @Test
    void snippet_findsAccentedTextFromUnaccentedTerm() {
        String body = "Mở đầu. ".repeat(20) + "Để được hoàn tiền, hãy liên hệ bộ phận hỗ trợ.";
        String snippet = KnowledgePublicContentService.snippet(body, "hoan tien");

        assertNotNull(snippet);
        assertTrue(snippet.startsWith("…"));
        assertTrue(snippet.contains("Để được hoàn tiền, hãy liên hệ bộ phận hỗ trợ."));
    }

    @Test
    void snippet_matchesBodyStoredWithCombiningMarks() {
        String decomposed = java.text.Normalizer.normalize("Chính sách hoàn tiền", java.text.Normalizer.Form.NFD);
        String body = "x ".repeat(100) + decomposed;

        String snippet = KnowledgePublicContentService.snippet(body, "hoan tien");

        assertNotNull(snippet);
        assertTrue(snippet.endsWith(decomposed));
    }
}
