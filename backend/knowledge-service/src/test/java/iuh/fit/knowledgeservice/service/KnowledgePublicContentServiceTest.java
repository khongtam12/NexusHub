package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.response.HelpCenterCategoryResponse;
import iuh.fit.knowledgeservice.dto.response.PublicContentResponse;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapper;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.KnowledgeFolder;
import iuh.fit.knowledgeservice.repository.HelpCenterArticleDailyViewsRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeFolderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KnowledgePublicContentServiceTest {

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

    private KnowledgeContent content(String id, String folderId) {
        return KnowledgeContent.builder()
                .id(id).tenantId("t1")
                .type(ContentType.PUBLIC_ARTICLE).status(ContentStatus.PUBLISHED)
                .helpcenterEnabled(true)
                .folder(folderId == null ? null : KnowledgeFolder.builder().id(folderId).build())
                .title("Article " + id)
                .body("body")
                .build();
    }

    @Test
    void listPublicCategories_countsGroupedByFolder() {
        when(contentRepository.findByTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(
                "t1", ContentType.PUBLIC_ARTICLE, ContentStatus.PUBLISHED))
                .thenReturn(List.of(content("c1", "f1"), content("c2", "f1"), content("c3", "f2")));
        when(folderRepository.findByTenantIdAndIdIn("t1", Set.of("f1", "f2")))
                .thenReturn(List.of(
                        KnowledgeFolder.builder().id("f1").tenantId("t1").name("Getting started").sortOrder(0).build(),
                        KnowledgeFolder.builder().id("f2").tenantId("t1").name("Billing").sortOrder(1).build()));

        List<HelpCenterCategoryResponse> result = service().listPublicCategories("t1");

        assertEquals(2, result.size());
        assertEquals("f1", result.get(0).getFolderId());
        assertEquals(2, result.get(0).getArticleCount());
        assertEquals("f2", result.get(1).getFolderId());
        assertEquals(1, result.get(1).getArticleCount());
    }

    @Test
    void listPublicCategories_nullFolderId_goesToUncategorized() {
        when(contentRepository.findByTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(any(), any(), any()))
                .thenReturn(List.of(content("c1", null)));

        List<HelpCenterCategoryResponse> result = service().listPublicCategories("t1");

        assertEquals(1, result.size());
        assertNull(result.get(0).getFolderId());
        assertEquals("Uncategorized", result.get(0).getName());
        assertEquals(1, result.get(0).getArticleCount());
    }

    @Test
    void listPublicCategories_uncategorizedAlwaysLast() {
        when(contentRepository.findByTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(any(), any(), any()))
                .thenReturn(List.of(content("c1", null), content("c2", "f1")));
        when(folderRepository.findByTenantIdAndIdIn("t1", Set.of("f1")))
                .thenReturn(List.of(KnowledgeFolder.builder().id("f1").tenantId("t1").name("Getting started").sortOrder(0).build()));

        List<HelpCenterCategoryResponse> result = service().listPublicCategories("t1");

        assertEquals(2, result.size());
        assertEquals("f1", result.get(0).getFolderId());
        assertNull(result.get(1).getFolderId());
        assertEquals("Uncategorized", result.get(1).getName());
    }

    @Test
    void listPublicCategories_folderIdWithoutMatchingFolder_mergesIntoUncategorized() {
        when(contentRepository.findByTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(any(), any(), any()))
                .thenReturn(List.of(content("c1", "deleted-folder")));
        when(folderRepository.findByTenantIdAndIdIn("t1", Set.of("deleted-folder")))
                .thenReturn(List.of());

        List<HelpCenterCategoryResponse> result = service().listPublicCategories("t1");

        assertEquals(1, result.size());
        assertNull(result.get(0).getFolderId());
        assertEquals("Uncategorized", result.get(0).getName());
        assertEquals(1, result.get(0).getArticleCount());
    }

    @Test
    void listPublicCategories_includesCollectionAppearance() {
        when(contentRepository.findByTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(any(), any(), any()))
                .thenReturn(List.of(content("c1", "f1")));
        when(folderRepository.findByTenantIdAndIdIn("t1", Set.of("f1")))
                .thenReturn(List.of(KnowledgeFolder.builder().id("f1").tenantId("t1").name("Billing").sortOrder(0)
                        .description("Invoices and payments").icon("credit-card").build()));

        HelpCenterCategoryResponse category = service().listPublicCategories("t1").get(0);

        assertEquals("Invoices and payments", category.getDescription());
        assertEquals("credit-card", category.getIcon());
    }

    @Test
    void listPopularContent_mostViewedPublicArticlesFirst() {
        when(contentRepository.findByTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(any(), any(), any()))
                .thenReturn(List.of(content("c1", null), content("c2", null), content("c3", null)));
        when(dailyViewsRepository.sumViewsByContent(eq("t1"), any()))
                .thenReturn(List.of(views("c1", 3), views("c2", 10), views("gone", 50), views("c3", 0)));
        when(mapper.toPublicContentSummaryResponse(any())).thenAnswer(inv -> {
            KnowledgeContent c = inv.getArgument(0);
            return PublicContentResponse.builder().id(c.getId()).title(c.getTitle()).build();
        });

        List<PublicContentResponse> result = service().listPopularContent("t1");

        // "gone" is no longer public and c3 has no views.
        assertEquals(List.of("c2", "c1"), result.stream().map(PublicContentResponse::getId).toList());
    }

    @Test
    void listPopularContent_keepsTopFive() {
        List<KnowledgeContent> contents = new java.util.ArrayList<>();
        List<HelpCenterArticleDailyViewsRepository.ContentViewsProjection> views = new java.util.ArrayList<>();
        for (int i = 1; i <= 7; i++) {
            contents.add(content("c" + i, null));
            views.add(views("c" + i, i));
        }
        when(contentRepository.findByTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(any(), any(), any()))
                .thenReturn(contents);
        when(dailyViewsRepository.sumViewsByContent(eq("t1"), any())).thenReturn(views);
        when(mapper.toPublicContentSummaryResponse(any())).thenAnswer(inv ->
                PublicContentResponse.builder().id(((KnowledgeContent) inv.getArgument(0)).getId()).build());

        List<PublicContentResponse> result = service().listPopularContent("t1");

        assertEquals(List.of("c7", "c6", "c5", "c4", "c3"), result.stream().map(PublicContentResponse::getId).toList());
    }

    @Test
    void listPopularContent_noPublicArticles_skipsViewQuery() {
        when(contentRepository.findByTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(any(), any(), any()))
                .thenReturn(List.of());

        assertTrue(service().listPopularContent("t1").isEmpty());
        verify(dailyViewsRepository, never()).sumViewsByContent(any(), any());
    }

    private static HelpCenterArticleDailyViewsRepository.ContentViewsProjection views(String contentId, long count) {
        return new HelpCenterArticleDailyViewsRepository.ContentViewsProjection() {
            @Override
            public String getContentId() {
                return contentId;
            }

            @Override
            public Long getViews() {
                return count;
            }
        };
    }
}
