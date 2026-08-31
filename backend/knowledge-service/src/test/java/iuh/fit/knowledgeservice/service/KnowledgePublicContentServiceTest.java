package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.response.HelpCenterCategoryResponse;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapper;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.KnowledgeFolder;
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
import static org.mockito.Mockito.when;

// knowledge-helpcenter-admin-plan-v0.1.md §4 P3 -- unit test cho phan gom
// nhom category (mock repository, KHONG can DB).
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

    private KnowledgePublicContentService service() {
        return new KnowledgePublicContentService(contentRepository, folderRepository, mapper,
                helpCenterSettingsService, teammateDirectory);
    }

    private KnowledgeContent content(String id, String folderId) {
        return KnowledgeContent.builder()
                .id(id).tenantId("t1")
                .type(ContentType.PUBLIC_ARTICLE).status(ContentStatus.PUBLISHED)
                .helpcenterEnabled(true)
                .folderId(folderId)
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
}
