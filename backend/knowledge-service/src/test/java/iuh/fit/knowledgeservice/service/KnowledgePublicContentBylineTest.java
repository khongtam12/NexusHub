package iuh.fit.knowledgeservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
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

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KnowledgePublicContentBylineTest {

    @Mock
    private KnowledgeContentRepository contentRepository;
    @Mock
    private KnowledgeFolderRepository folderRepository;
    @Mock
    private HelpCenterSettingsService helpCenterSettingsService;
    @Mock
    private TeammateDirectory teammateDirectory;
    @Mock
    private HelpCenterArticleDailyViewsRepository dailyViewsRepository;

    private final KnowledgeMapper mapper = new iuh.fit.knowledgeservice.mapper.KnowledgeMapperImpl();

    private KnowledgePublicContentService service() {
        return new KnowledgePublicContentService(contentRepository, folderRepository, mapper,
                helpCenterSettingsService, teammateDirectory, dailyViewsRepository);
    }

    private KnowledgeContent article() {
        return KnowledgeContent.builder()
                .id("c1").tenantId("t1")
                .type(ContentType.PUBLIC_ARTICLE).status(ContentStatus.PUBLISHED)
                .helpcenterEnabled(true)
                .title("How billing works")
                .body("Full article body")
                .authorId("user-1")
                .build();
    }

    @Test
    void listPublicContent_attachesResolvedAuthorName() {
        when(contentRepository.findByTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(any(), any(), any()))
                .thenReturn(List.of(article()));
        when(teammateDirectory.forTenant("t1"))
                .thenReturn(Map.of("user-1", new TeammateDirectory.Teammate("Truong Truong", "https://cdn/u1.png")));

        List<PublicContentResponse> result = service().listPublicContent("t1");

        assertEquals("Truong Truong", result.get(0).getAuthorName());
        assertEquals("https://cdn/u1.png", result.get(0).getAuthorAvatarUrl());
    }

    @Test
    void listPublicContent_omitsBody_butDetailKeepsIt() {
        when(contentRepository.findByTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(any(), any(), any()))
                .thenReturn(List.of(article()));
        when(contentRepository.findByIdAndTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(
                any(), any(), any(), any())).thenReturn(java.util.Optional.of(article()));
        when(teammateDirectory.forTenant("t1")).thenReturn(Map.of());

        assertNull(service().listPublicContent("t1").get(0).getBody());
        assertEquals("Full article body", service().getPublicContent("t1", "c1").getBody());
    }

    @Test
    void listPublicContent_whenLookupEmpty_stillReturnsAllArticles() {
        when(contentRepository.findByTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(any(), any(), any()))
                .thenReturn(List.of(article()));
        when(teammateDirectory.forTenant("t1")).thenReturn(Map.of());

        List<PublicContentResponse> result = service().listPublicContent("t1");

        assertEquals(1, result.size());
        assertNull(result.get(0).getAuthorName());
    }

    @Test
    void publicPayload_neverContainsInternalIdentifiers() throws Exception {
        when(contentRepository.findByTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(any(), any(), any()))
                .thenReturn(List.of(article()));
        when(teammateDirectory.forTenant("t1"))
                .thenReturn(Map.of("user-1", new TeammateDirectory.Teammate("Truong Truong", null)));

        String json = new ObjectMapper().writeValueAsString(service().listPublicContent("t1"));

        assertFalse(json.contains("authorId"), "public payload must not expose authorId");
        assertFalse(json.contains("user-1"), "public payload must not expose raw user ids");
        assertFalse(json.contains("email"), "public payload must not expose email");
        assertFalse(json.contains("ownerId"), "public payload must not expose ownerId");
    }
}
