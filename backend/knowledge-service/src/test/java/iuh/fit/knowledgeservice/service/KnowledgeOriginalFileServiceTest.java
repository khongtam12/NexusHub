package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import iuh.fit.knowledgeservice.service.crawl.SafeHttpFetcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KnowledgeOriginalFileServiceTest {

    @Mock private KnowledgeContentRepository contentRepository;
    @Mock private KnowledgeSourceRepository sourceRepository;
    @Mock private SafeHttpFetcher fetcher;

    private KnowledgeOriginalFileService service;

    @BeforeEach
    void setUp() {
        service = new KnowledgeOriginalFileService(
                contentRepository,
                sourceRepository,
                fetcher);
    }

    @Test
    void downloadsPdfOnlyAfterContentAndSourceBelongToTenant() throws Exception {
        byte[] pdf = "%PDF-1.7".getBytes(StandardCharsets.UTF_8);
        KnowledgeContent content = KnowledgeContent.builder()
                .id("content-1")
                .tenantId("tenant-1")
                .sourceId("source-1")
                .title("Employee handbook")
                .build();
        KnowledgeSource source = KnowledgeSource.builder()
                .id("source-1")
                .tenantId("tenant-1")
                .connectorKind(ConnectorKind.PDF_UPLOAD)
                .config("{\"fileUrl\":\"https://storage.example/handbook.pdf\"}")
                .build();

        when(contentRepository.findByIdAndTenantId("content-1", "tenant-1"))
                .thenReturn(Optional.of(content));
        when(sourceRepository.findByIdAndTenantId("source-1", "tenant-1"))
                .thenReturn(Optional.of(source));
        when(fetcher.fetch("https://storage.example/handbook.pdf"))
                .thenReturn(new SafeHttpFetcher.FetchResult(
                        pdf,
                        "application/pdf; charset=binary",
                        "https://storage.example/handbook.pdf"));

        OriginalKnowledgeFile result = service.download("tenant-1", "content-1");

        assertArrayEquals(pdf, result.bytes());
        assertEquals("application/pdf", result.contentType());
        assertEquals("Employee handbook.pdf", result.fileName());
    }

    @Test
    void doesNotResolveSourceWhenContentIsOutsideTenant() {
        when(contentRepository.findByIdAndTenantId("content-1", "tenant-2"))
                .thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.download("tenant-2", "content-1"));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
        verify(sourceRepository, never()).findByIdAndTenantId("source-1", "tenant-2");
    }

    @Test
    void rejectsNonPdfConnectorBeforeFetchingRemoteData() throws Exception {
        KnowledgeContent content = KnowledgeContent.builder()
                .id("content-1")
                .tenantId("tenant-1")
                .sourceId("source-1")
                .build();
        KnowledgeSource source = KnowledgeSource.builder()
                .id("source-1")
                .tenantId("tenant-1")
                .connectorKind(ConnectorKind.WEBSITE_CRAWL)
                .config("{\"seedUrl\":\"https://example.com\"}")
                .build();
        when(contentRepository.findByIdAndTenantId("content-1", "tenant-1"))
                .thenReturn(Optional.of(content));
        when(sourceRepository.findByIdAndTenantId("source-1", "tenant-1"))
                .thenReturn(Optional.of(source));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.download("tenant-1", "content-1"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verify(fetcher, never()).fetch("https://example.com");
    }

    @Test
    void rejectsRemoteResponseThatIsNotPdf() throws Exception {
        KnowledgeContent content = KnowledgeContent.builder()
                .id("content-1")
                .tenantId("tenant-1")
                .sourceId("source-1")
                .build();
        KnowledgeSource source = KnowledgeSource.builder()
                .id("source-1")
                .tenantId("tenant-1")
                .connectorKind(ConnectorKind.PDF_UPLOAD)
                .config("{\"fileUrl\":\"https://storage.example/file\"}")
                .build();
        when(contentRepository.findByIdAndTenantId("content-1", "tenant-1"))
                .thenReturn(Optional.of(content));
        when(sourceRepository.findByIdAndTenantId("source-1", "tenant-1"))
                .thenReturn(Optional.of(source));
        when(fetcher.fetch("https://storage.example/file"))
                .thenReturn(new SafeHttpFetcher.FetchResult(
                        "not a pdf".getBytes(StandardCharsets.UTF_8),
                        "text/html",
                        "https://storage.example/file"));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.download("tenant-1", "content-1"));

        assertEquals(HttpStatus.UNSUPPORTED_MEDIA_TYPE, exception.getStatusCode());
    }
}
