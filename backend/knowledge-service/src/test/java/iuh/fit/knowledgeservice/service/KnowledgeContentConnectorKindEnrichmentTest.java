package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.response.ContentResponse;
import iuh.fit.knowledgeservice.dto.response.ContentSummaryResponse;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapper;
import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.ContentSource;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.repository.HelpCenterArticleDailyViewsRepository;
import iuh.fit.knowledgeservice.repository.HelpCenterArticleFeedbackRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentVersionRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeFolderRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeOutboxEventRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import iuh.fit.knowledgeservice.service.media.MediaMirrorService;
import iuh.fit.knowledgeservice.service.media.ContentVersionMediaService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KnowledgeContentConnectorKindEnrichmentTest {

    @Mock
    private KnowledgeContentRepository contentRepository;
    @Mock
    private KnowledgeContentVersionRepository versionRepository;
    @Mock
    private KnowledgeOutboxEventRepository outboxRepository;
    @Mock
    private KnowledgeMapper mapper;
    @Mock
    private KnowledgeSourceRepository sourceRepository;
    @Mock
    private KnowledgeFolderRepository folderRepository;
    @Mock
    private MediaMirrorService mediaMirrorService;
    @Mock
    private ContentVersionMediaService versionMediaService;
    @Mock
    private HelpCenterArticleDailyViewsRepository helpCenterViewsRepository;
    @Mock
    private HelpCenterArticleFeedbackRepository helpCenterFeedbackRepository;
    @Mock
    private KnowledgeTagService knowledgeTagService;

    private KnowledgeContentService service() {
        return new KnowledgeContentService(contentRepository, versionRepository, outboxRepository, mapper,
                sourceRepository, folderRepository, mediaMirrorService, versionMediaService,
                helpCenterViewsRepository, helpCenterFeedbackRepository, knowledgeTagService);
    }

    private KnowledgeContent content(String id, String sourceId) {
        return KnowledgeContent.builder()
                .id(id).tenantId("t1")
                .type(ContentType.PUBLIC_ARTICLE).title("Title")
                .source(sourceId != null ? ContentSource.IMPORT : ContentSource.MANUAL)
                .sourceId(sourceId)
                .build();
    }

    @Test
    void importedContent_getsConnectorKindFromItsSource() {
        KnowledgeContent githubContent = content("c1", "src-github");
        when(contentRepository.findByTenantId("t1")).thenReturn(List.of(githubContent));
        when(mapper.toContentSummaryResponse(githubContent))
                .thenReturn(ContentSummaryResponse.builder().id("c1").sourceId("src-github").build());
        when(sourceRepository.findAllById(anySet())).thenReturn(
                List.of(KnowledgeSource.builder().id("src-github").connectorKind(ConnectorKind.GITHUB).build()));

        List<ContentSummaryResponse> result = service().listContent("t1", null);

        assertEquals(ConnectorKind.GITHUB, result.get(0).getConnectorKind());
    }

    @Test
    void importedPdfDetail_getsConnectorKindFromItsSource() {
        KnowledgeContent pdfContent = content("c-pdf", "src-pdf");
        ContentResponse mapped = ContentResponse.builder()
                .id("c-pdf")
                .source(ContentSource.IMPORT)
                .sourceId("src-pdf")
                .build();
        when(contentRepository.findByIdAndTenantId("c-pdf", "t1")).thenReturn(Optional.of(pdfContent));
        when(mapper.toContentResponse(pdfContent)).thenReturn(mapped);
        when(sourceRepository.findByIdAndTenantId("src-pdf", "t1")).thenReturn(Optional.of(
                KnowledgeSource.builder().id("src-pdf").connectorKind(ConnectorKind.PDF_UPLOAD).build()));
        when(mediaMirrorService.listAttachments("c-pdf")).thenReturn(List.of());

        ContentResponse result = service().getContent("t1", "c-pdf");

        assertEquals(ConnectorKind.PDF_UPLOAD, result.getConnectorKind());
    }

    @Test
    void manuallyWrittenContent_hasNullConnectorKind_noNpeOnEmptySourceIdSet() {
        KnowledgeContent manual = content("c2", null);
        when(contentRepository.findByTenantId("t1")).thenReturn(List.of(manual));
        when(mapper.toContentSummaryResponse(manual)).thenReturn(ContentSummaryResponse.builder().id("c2").build());
        when(sourceRepository.findAllById(anySet())).thenReturn(List.of());

        List<ContentSummaryResponse> result = service().listContent("t1", null);

        assertNull(result.get(0).getConnectorKind());
    }

    @Test
    void multipleContentsFromSameSource_batchLookupNotNPlusOne() {
        KnowledgeContent c1 = content("c1", "src-1");
        KnowledgeContent c2 = content("c2", "src-1");
        when(contentRepository.findByTenantId("t1")).thenReturn(List.of(c1, c2));
        when(mapper.toContentSummaryResponse(c1)).thenReturn(ContentSummaryResponse.builder().id("c1").sourceId("src-1").build());
        when(mapper.toContentSummaryResponse(c2)).thenReturn(ContentSummaryResponse.builder().id("c2").sourceId("src-1").build());
        when(sourceRepository.findAllById(anySet())).thenReturn(
                List.of(KnowledgeSource.builder().id("src-1").connectorKind(ConnectorKind.WEBSITE_CRAWL).build()));

        List<ContentSummaryResponse> result = service().listContent("t1", null);

        assertEquals(ConnectorKind.WEBSITE_CRAWL, result.get(0).getConnectorKind());
        assertEquals(ConnectorKind.WEBSITE_CRAWL, result.get(1).getConnectorKind());
    }
}
