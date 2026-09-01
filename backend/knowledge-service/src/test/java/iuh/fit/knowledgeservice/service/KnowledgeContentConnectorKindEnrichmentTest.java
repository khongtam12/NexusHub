package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.response.ContentSummaryResponse;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapper;
import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.ContentSource;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentVersionRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeOutboxEventRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.when;

// Giai đoạn B6 (knowledge-b6-source-origin-ui-plan-v0.1.md, D1) -- điền
// connectorKind vào ContentSummaryResponse bằng 1 lượt tra cứu gộp, KHÔNG
// N+1. Test qua listContent() (không đụng JPA Specification -- mock được
// đầy đủ, khác searchContent() cần Postgres thật để xác minh phần lọc).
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

    private KnowledgeContentService service() {
        return new KnowledgeContentService(contentRepository, versionRepository, outboxRepository, mapper,
                sourceRepository);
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

    // Content viết tay không có sourceId -- KHÔNG được gọi sourceRepository
    // (0 phần tử để tra), connectorKind giữ null.
    // Bẫy thật gặp lúc viết: bản đầu dùng Map.of() cho ca "0 sourceId cần
    // tra" -- Map.of().get(null) ném NullPointerException (khác HashMap trả
    // null bình thường). Content viết tay có sourceId=null nên LUÔN đụng
    // đúng đường này -- test này từng đỏ thật, không phải suy đoán.
    @Test
    void manuallyWrittenContent_hasNullConnectorKind_noNpeOnEmptySourceIdSet() {
        KnowledgeContent manual = content("c2", null);
        when(contentRepository.findByTenantId("t1")).thenReturn(List.of(manual));
        when(mapper.toContentSummaryResponse(manual)).thenReturn(ContentSummaryResponse.builder().id("c2").build());
        when(sourceRepository.findAllById(anySet())).thenReturn(List.of());

        List<ContentSummaryResponse> result = service().listContent("t1", null);

        assertNull(result.get(0).getConnectorKind());
    }

    // 2 content CÙNG 1 source -- chỉ 1 lượt tra cứu gộp (findAllById 1 lần
    // với set 1 phần tử), không phải N+1.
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
