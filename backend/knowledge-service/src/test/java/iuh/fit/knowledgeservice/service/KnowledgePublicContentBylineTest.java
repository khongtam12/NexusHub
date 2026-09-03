package iuh.fit.knowledgeservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.knowledgeservice.dto.response.PublicContentResponse;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapper;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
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

// knowledge-helpcenter-ui-polish-plan-v0.1.md §4 P9, D26/D28.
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

    // Mapper THAT (khong mock) -- can no chay de kiem tra ca hop dong
    // "nhanh danh sach khong tra body" (D36).
    private final KnowledgeMapper mapper = new iuh.fit.knowledgeservice.mapper.KnowledgeMapperImpl();

    private KnowledgePublicContentService service() {
        return new KnowledgePublicContentService(contentRepository, folderRepository, mapper,
                helpCenterSettingsService, teammateDirectory);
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

    // D36 -- nhanh danh sach KHONG tra body; nhanh chi tiet VAN tra.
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

    // Fail-soft: khong tra duoc ten thi van tra du danh sach bai, chi thieu
    // byline. Day la ca de vo nhat neu ai do sau nay doi withAuthor() thanh
    // "khong co tac gia thi bo qua bai".
    @Test
    void listPublicContent_whenLookupEmpty_stillReturnsAllArticles() {
        when(contentRepository.findByTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(any(), any(), any()))
                .thenReturn(List.of(article()));
        when(teammateDirectory.forTenant("t1")).thenReturn(Map.of());

        List<PublicContentResponse> result = service().listPublicContent("t1");

        assertEquals(1, result.size());
        assertNull(result.get(0).getAuthorName());
    }

    // D28 -- chot chan hoi quy: id noi bo va email TUYET DOI khong duoc di ra
    // route public. Kiem tra tren JSON that, khong phai tren getter (them
    // field vao DTO ma quen la loi im lang, JSON thi bat duoc).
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
