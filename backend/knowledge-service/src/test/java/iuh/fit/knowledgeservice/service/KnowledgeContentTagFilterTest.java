package iuh.fit.knowledgeservice.service;

import feign.FeignException;
import feign.Request;
import iuh.fit.knowledgeservice.client.TaxonomyServiceClient;
import iuh.fit.knowledgeservice.dto.response.ContentSummaryResponse;
import iuh.fit.knowledgeservice.dto.response.PageResponse;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapper;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.repository.HelpCenterArticleDailyViewsRepository;
import iuh.fit.knowledgeservice.repository.HelpCenterArticleFeedbackRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentVersionRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeFolderRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeOutboxEventRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import iuh.fit.knowledgeservice.service.media.ContentVersionMediaService;
import iuh.fit.knowledgeservice.service.media.MediaMirrorService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KnowledgeContentTagFilterTest {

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
    @Mock
    private TaxonomyServiceClient taxonomyServiceClient;

    private KnowledgeContentService service() {
        return new KnowledgeContentService(contentRepository, versionRepository, outboxRepository, mapper,
                sourceRepository, folderRepository, mediaMirrorService, versionMediaService,
                helpCenterViewsRepository, helpCenterFeedbackRepository, knowledgeTagService);
    }

    private PageResponse<ContentSummaryResponse> search(String... tagIds) {
        return service().searchContent("t1", null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, tagIds == null ? null : List.of(tagIds), 0, 20, null);
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchWithoutTag_neverAsksTaxonomy() {
        when(contentRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        search((String[]) null);

        verifyNoInteractions(knowledgeTagService);
    }

    @Test
    @SuppressWarnings("unchecked")
    void tagWithoutContent_returnsEmptyPageWithoutQuerying() {
        when(knowledgeTagService.listContentIdsForTags("t1", List.of("tag-1"))).thenReturn(List.of());

        PageResponse<ContentSummaryResponse> result = search("tag-1");

        assertEquals(0, result.getTotalElements());
        assertEquals(List.of(), result.getItems());
        verify(contentRepository, never()).findAll(any(Specification.class), any(Pageable.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void taggedContent_isQueried() {
        KnowledgeContent content = KnowledgeContent.builder().id("c1").tenantId("t1").build();
        ContentSummaryResponse dto = new ContentSummaryResponse();
        when(knowledgeTagService.listContentIdsForTags("t1", List.of("tag-1"))).thenReturn(List.of("c1"));
        when(contentRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(content)));
        when(sourceRepository.findAllById(anySet())).thenReturn(List.of());
        when(mapper.toContentSummaryResponse(content)).thenReturn(dto);

        PageResponse<ContentSummaryResponse> result = search("tag-1");

        assertEquals(List.of(dto), result.getItems());
    }

    @Test
    void severalTags_matchContentCarryingAnyOfThem() {
        when(taxonomyServiceClient.listEntityIdsForTag("tag-1", "t1", "KNOWLEDGE_CONTENT")).thenReturn(List.of("c1", "c2"));
        when(taxonomyServiceClient.listEntityIdsForTag("tag-2", "t1", "KNOWLEDGE_CONTENT")).thenReturn(List.of("c2", "c3"));
        KnowledgeTagService tagService = new KnowledgeTagService(taxonomyServiceClient, contentRepository);

        assertEquals(List.of("c1", "c2", "c3"), tagService.listContentIdsForTags("t1", List.of("tag-1", "tag-2")));
    }

    @Test
    void blankAndDuplicateTagIds_areDroppedBeforeAskingTaxonomy() {
        when(knowledgeTagService.listContentIdsForTags("t1", List.of("tag-1"))).thenReturn(List.of());

        search(" ", "tag-1", " tag-1 ");

        verify(knowledgeTagService).listContentIdsForTags("t1", List.of("tag-1"));
    }

    @Test
    void tooManyTags_isRejected() {
        String[] tags = java.util.stream.IntStream.range(0, 21).mapToObj(i -> "tag-" + i).toArray(String[]::new);

        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> search(tags));
        assertEquals(HttpStatus.BAD_REQUEST, e.getStatusCode());
        verifyNoInteractions(knowledgeTagService);
    }

    @Test
    void taxonomyOutage_failsTheTagFilterWith503() {
        Request request = Request.create(Request.HttpMethod.GET, "http://taxonomy/api/v1/tags/tag-1/entities",
                Map.of(), new byte[0], StandardCharsets.UTF_8, null);
        when(taxonomyServiceClient.listEntityIdsForTag("tag-1", "t1", "KNOWLEDGE_CONTENT"))
                .thenThrow(new FeignException.ServiceUnavailable("down", request, null, null));
        KnowledgeTagService tagService = new KnowledgeTagService(taxonomyServiceClient, contentRepository);

        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> tagService.listContentIdsForTags("t1", List.of("tag-1")));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, e.getStatusCode());
    }
}
