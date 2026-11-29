package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.client.StorageServiceClient;
import iuh.fit.knowledgeservice.dto.request.CreateSourceRequest;
import iuh.fit.knowledgeservice.dto.request.UpdateSourceRequest;
import iuh.fit.knowledgeservice.dto.response.SourceResponse;
import iuh.fit.knowledgeservice.dto.response.SourcePageResponse;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapper;
import iuh.fit.knowledgeservice.dto.response.StorageObjectMetadataResponse;
import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.model.SourceSyncStatus;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeFolderRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import iuh.fit.knowledgeservice.repository.SourceSyncRunRepository;
import iuh.fit.knowledgeservice.service.plan.PlanEntitlementGuard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KnowledgeSourceLifecycleTest {

    @Mock private KnowledgeSourceRepository sourceRepository;
    @Mock private KnowledgeContentRepository contentRepository;
    @Mock private KnowledgeFolderRepository folderRepository;
    @Mock private KnowledgeContentService contentService;
    @Mock private StorageServiceClient storageServiceClient;
    @Mock private SourceSyncRunService runService;
    @Mock private SourceSyncRunRepository runRepository;
    @Mock private SourceSyncRunner syncRunner;
    @Mock private KnowledgeMapper mapper;
    @Mock private StorageObjectMetadataService storageMetadataService;
    @Mock private PlanEntitlementGuard planEntitlementGuard;

    private KnowledgeSourceService service;

    @BeforeEach
    void setUp() {
        service = new KnowledgeSourceService(
                sourceRepository,
                contentRepository,
                folderRepository,
                contentService,
                storageServiceClient,
                runService,
                runRepository,
                syncRunner,
                mapper,
                storageMetadataService,
                planEntitlementGuard,
                new KnowledgePdfStorage(storageServiceClient, "internal"));
    }

    @Test
    void renamingPdfSourceUpdatesItsPublishedContentSoAiReindexEventCanBeCreated() {
        KnowledgeSource source = KnowledgeSource.builder()
                .id("source-1")
                .tenantId("tenant-1")
                .connectorKind(ConnectorKind.PDF_UPLOAD)
                .name("Old handbook")
                .config("{\"fileUrl\":\"https://storage/handbook.pdf\"}")
                .build();
        KnowledgeContent content = KnowledgeContent.builder()
                .id("content-1")
                .tenantId("tenant-1")
                .sourceId("source-1")
                .title("Old handbook")
                .status(ContentStatus.PUBLISHED)
                .build();
        SourceResponse response = SourceResponse.builder().id("source-1").build();

        when(sourceRepository.findByIdAndTenantId("source-1", "tenant-1")).thenReturn(Optional.of(source));
        when(sourceRepository.save(source)).thenReturn(source);
        when(contentRepository.findByTenantIdAndSourceId("tenant-1", "source-1"))
                .thenReturn(List.of(content));
        when(mapper.toSourceResponse(source)).thenReturn(response);
        when(contentRepository.findFirstByTenantIdAndSourceIdOrderByUpdatedAtDesc("tenant-1", "source-1"))
                .thenReturn(Optional.of(content));

        service.updateSource(
                "tenant-1",
                "source-1",
                UpdateSourceRequest.builder().name("New handbook").build(),
                "owner-1");

        verify(contentService).updateContent(
                org.mockito.ArgumentMatchers.eq("tenant-1"),
                org.mockito.ArgumentMatchers.eq("content-1"),
                argThat(request -> "New handbook".equals(request.getTitle())),
                org.mockito.ArgumentMatchers.eq("owner-1"));
    }

    @Test
    void creatingSourceRejectsAnExistingNormalizedNameForTheSameConnector() {
        when(sourceRepository.existsByTenantIdAndConnectorKindAndNormalizedName(
                "tenant-1", ConnectorKind.PDF_UPLOAD, "6_microservice"))
                .thenReturn(true);

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> service.createSource(
                        "tenant-1",
                        CreateSourceRequest.builder()
                                .connectorKind(ConnectorKind.PDF_UPLOAD)
                                .name("  6_Microservice  ")
                                .config("{}")
                                .build()));

        assertEquals(409, error.getStatusCode().value());
        verify(sourceRepository, never()).save(any());
    }

    @Test
    void renamingSourceRejectsAnotherSourceWithTheSameNormalizedName() {
        KnowledgeSource source = KnowledgeSource.builder()
                .id("source-1")
                .tenantId("tenant-1")
                .connectorKind(ConnectorKind.PDF_UPLOAD)
                .name("Old name")
                .normalizedName("old name")
                .config("{}")
                .build();
        when(sourceRepository.findByIdAndTenantId("source-1", "tenant-1"))
                .thenReturn(Optional.of(source));
        when(sourceRepository.existsByTenantIdAndConnectorKindAndNormalizedNameAndIdNot(
                "tenant-1", ConnectorKind.PDF_UPLOAD, "6_microservice", "source-1"))
                .thenReturn(true);

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> service.updateSource(
                        "tenant-1",
                        "source-1",
                        UpdateSourceRequest.builder().name("6_Microservice").build(),
                        "owner-1"));

        assertEquals(409, error.getStatusCode().value());
        verify(sourceRepository, never()).save(any());
    }

    @Test
    void creatingSourceStoresTrimmedDisplayNameAndNormalizedName() {
        SourceResponse response = SourceResponse.builder().id("source-1").build();
        when(sourceRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(mapper.toSourceResponse(any())).thenReturn(response);
        when(storageMetadataService.requireMetadata("knowledges/pdf/tenant-1/team-handbook.pdf"))
                .thenReturn(new StorageObjectMetadataResponse(
                        "knowledges/pdf/tenant-1/team-handbook.pdf", 2048L, "application/pdf"));

        service.createSource(
                "tenant-1",
                CreateSourceRequest.builder()
                        .connectorKind(ConnectorKind.PDF_UPLOAD)
                        .name("  Team   Handbook  ")
                        .config("{\"storageKey\":\"knowledges/pdf/tenant-1/team-handbook.pdf\"}")
                        .build());

        verify(sourceRepository).save(argThat(source ->
                "Team Handbook".equals(source.getName())
                        && "team handbook".equals(source.getNormalizedName())
                        && source.getSourceSizeBytes() == 2048L));
        verify(planEntitlementGuard).requireQuotaCapacity(
                "tenant-1", "MAX_KB_SIZE_MB", 0L, 2048L);
        verify(sourceRepository).flush();
    }

    @Test
    void creatingPdfReconcilesLegacyPdfSizesBeforeCheckingTenantQuota() {
        KnowledgeSource legacy = KnowledgeSource.builder()
                .id("legacy-source")
                .tenantId("tenant-1")
                .connectorKind(ConnectorKind.PDF_UPLOAD)
                .name("Legacy handbook")
                .config("{\"storageKey\":\"knowledges/pdf/tenant-1/legacy.pdf\"}")
                .sourceSizeBytes(0L)
                .build();
        when(sourceRepository.findByTenantIdAndConnectorKindAndSourceSizeBytes(
                "tenant-1", ConnectorKind.PDF_UPLOAD, 0L))
                .thenReturn(List.of(legacy));
        when(storageMetadataService.requireMetadata("knowledges/pdf/tenant-1/new.pdf"))
                .thenReturn(new StorageObjectMetadataResponse(
                        "knowledges/pdf/tenant-1/new.pdf", 2048L, "application/pdf"));
        when(storageMetadataService.requireMetadata("knowledges/pdf/tenant-1/legacy.pdf"))
                .thenReturn(new StorageObjectMetadataResponse(
                        "knowledges/pdf/tenant-1/legacy.pdf", 4096L, "application/pdf"));
        when(sourceRepository.sumSourceSizeBytesByTenantId("tenant-1")).thenReturn(4096L);
        when(sourceRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(mapper.toSourceResponse(any())).thenReturn(SourceResponse.builder().id("new-source").build());

        service.createSource(
                "tenant-1",
                CreateSourceRequest.builder()
                        .connectorKind(ConnectorKind.PDF_UPLOAD)
                        .name("New handbook")
                        .config("{\"storageKey\":\"knowledges/pdf/tenant-1/new.pdf\"}")
                        .build());

        assertEquals(4096L, legacy.getSourceSizeBytes());
        verify(sourceRepository).saveAll(List.of(legacy));
        verify(planEntitlementGuard).requireQuotaCapacity(
                "tenant-1", "MAX_KB_SIZE_MB", 4096L, 2048L);
    }

    @Test
    void listingLegacyPdfSourceBackfillsItsContentLink() {
        KnowledgeSource source = KnowledgeSource.builder()
                .id("source-1")
                .tenantId("tenant-1")
                .connectorKind(ConnectorKind.PDF_UPLOAD)
                .name("Handbook")
                .config("{\"fileUrl\":\"https://storage/handbook.pdf\"}")
                .build();
        KnowledgeContent content = KnowledgeContent.builder().id("content-1").build();
        SourceResponse response = SourceResponse.builder().id("source-1").build();
        when(sourceRepository.findByTenantId("tenant-1")).thenReturn(List.of(source));
        when(mapper.toSourceResponse(source)).thenReturn(response);
        when(contentRepository.findFirstByTenantIdAndSourceIdOrderByUpdatedAtDesc("tenant-1", "source-1"))
                .thenReturn(Optional.of(content));

        SourceResponse item = service.listSources("tenant-1").get(0);

        assertEquals("content-1", item.getLastContentId());
    }

    @Test
    void pagedSourcesReturnFilteredPageAndTenantWideSummary() {
        KnowledgeSource source = KnowledgeSource.builder()
                .id("source-1")
                .tenantId("tenant-1")
                .connectorKind(ConnectorKind.PDF_UPLOAD)
                .syncStatus(SourceSyncStatus.ACTIVE)
                .name("Handbook")
                .config("{}")
                .build();
        SourceResponse response = SourceResponse.builder()
                .id("source-1")
                .lastContentId("content-1")
                .build();
        when(sourceRepository.findAll(any(Specification.class), any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(source), PageRequest.of(0, 5), 12));
        when(mapper.toSourceResponse(source)).thenReturn(response);
        when(sourceRepository.countByTenantId("tenant-1")).thenReturn(15L);
        when(sourceRepository.countByTenantIdAndSyncStatus("tenant-1", SourceSyncStatus.ACTIVE))
                .thenReturn(10L);
        when(sourceRepository.countByTenantIdAndSyncStatus("tenant-1", SourceSyncStatus.UNVERIFIED))
                .thenReturn(3L);
        when(sourceRepository.countByTenantIdAndSyncStatus("tenant-1", SourceSyncStatus.BROKEN))
                .thenReturn(2L);

        SourcePageResponse page = service.searchSources(
                "tenant-1", "hand", ConnectorKind.PDF_UPLOAD, SourceSyncStatus.ACTIVE,
                0, 5, "lastSyncedAt,desc");

        assertEquals(1, page.getItems().size());
        assertEquals(12, page.getTotalElements());
        assertEquals(3, page.getTotalPages());
        assertEquals(15, page.getAllSourceCount());
        assertEquals(10, page.getReadySourceCount());
        assertEquals(3, page.getSyncingSourceCount());
        assertEquals(2, page.getWarningSourceCount());
    }

    @Test
    void deletingSourceWithContentsDeletesEachContentAndThereforePublishesRemovalEvents() {
        KnowledgeSource source = KnowledgeSource.builder()
                .id("source-1")
                .tenantId("tenant-1")
                .connectorKind(ConnectorKind.WEBSITE_CRAWL)
                .name("Docs")
                .config("{}")
                .build();
        KnowledgeContent first = KnowledgeContent.builder().id("content-1").build();
        KnowledgeContent second = KnowledgeContent.builder().id("content-2").build();
        when(sourceRepository.findByIdAndTenantId("source-1", "tenant-1")).thenReturn(Optional.of(source));
        when(contentRepository.findByTenantIdAndSourceId("tenant-1", "source-1"))
                .thenReturn(List.of(first, second));

        service.deleteSource("tenant-1", "source-1", true);

        verify(contentService).deleteContent("tenant-1", "content-1");
        verify(contentService).deleteContent("tenant-1", "content-2");
    }

    @Test
    void deletingOnlyConnectorKeepsContentAndDoesNotPublishRemovalEvents() {
        KnowledgeSource source = KnowledgeSource.builder()
                .id("source-1")
                .tenantId("tenant-1")
                .connectorKind(ConnectorKind.WEBSITE_CRAWL)
                .name("Docs")
                .config("{}")
                .build();
        KnowledgeContent content = KnowledgeContent.builder().id("content-1").build();
        when(sourceRepository.findByIdAndTenantId("source-1", "tenant-1")).thenReturn(Optional.of(source));
        when(contentRepository.findByTenantIdAndSourceId("tenant-1", "source-1"))
                .thenReturn(List.of(content));

        service.deleteSource("tenant-1", "source-1", false);

        verify(contentService, never()).deleteContent("tenant-1", "content-1");
    }
}
