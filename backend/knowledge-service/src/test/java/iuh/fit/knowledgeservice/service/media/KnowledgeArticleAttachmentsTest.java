package iuh.fit.knowledgeservice.service.media;

import iuh.fit.knowledgeservice.client.StorageServiceClient;
import iuh.fit.knowledgeservice.dto.response.KnowledgePdfReadResponse;
import iuh.fit.knowledgeservice.model.ContentMedia;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.MediaAsset;
import iuh.fit.knowledgeservice.repository.ContentMediaRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.MediaAssetRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class KnowledgeArticleAttachmentsTest {
    private static final String REF = "/api/v1/knowledge/contents/article/attachments/asset";
    private static final String KEY = "knowledge-attachments/v2/tenant/article/" + "a".repeat(64);
    private final KnowledgeContentRepository contents = mock(KnowledgeContentRepository.class);
    private final ContentMediaRepository links = mock(ContentMediaRepository.class);
    private final MediaAssetRepository assets = mock(MediaAssetRepository.class);
    private final StorageServiceClient storage = mock(StorageServiceClient.class);
    private final KnowledgeArticleAttachments service = new KnowledgeArticleAttachments(contents, links, assets, storage);

    @BeforeEach
    void configure() {
        ReflectionTestUtils.setField(service, "token", "test-internal-token");
    }

    @Test
    void uploadReturnsArticleReferenceAndNeverStoresTemporaryUrl() throws Exception {
        var content = KnowledgeContent.builder().status(ContentStatus.DRAFT).build();
        var bytes = new byte[] {1, 2, 3};
        when(contents.findByIdAndTenantId("article", "tenant")).thenReturn(Optional.of(content));
        when(assets.save(any())).thenAnswer(call -> {
            MediaAsset asset = call.getArgument(0);
            assertEquals("", asset.getPublicUrl());
            assertTrue(asset.getS3Key().startsWith("knowledge-attachments/v2/tenant/article/"));
            asset.setId("asset");
            return asset;
        });
        assertEquals(REF, service.upload("tenant", "article", new MockMultipartFile("file", "report.xlsx", null, bytes)));
        verify(storage).storeKnowledgeAttachment(eq("test-internal-token"), eq("tenant"), eq("article"), anyString(), eq(bytes));
        verify(links).save(argThat(link -> "report.xlsx".equals(link.getSourceLocator()) && link.getContent() == content));
    }

    @Test
    void uploadStoresTheDetectedTypeRatherThanTheClaimedOne() throws Exception {
        var content = KnowledgeContent.builder().status(ContentStatus.DRAFT).build();
        when(contents.findByIdAndTenantId("article", "tenant")).thenReturn(Optional.of(content));
        when(assets.save(any())).thenAnswer(call -> {
            MediaAsset asset = call.getArgument(0);
            asset.setId("asset");
            return asset;
        });

        service.upload("tenant", "article", new MockMultipartFile("file", "guide.pdf", "text/html",
                "%PDF-1.7\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII)));

        verify(assets).save(argThat(asset -> "application/pdf".equals(asset.getContentType())));
    }

    @Test
    void uploadRefusesFilesThatRunCode() {
        var content = KnowledgeContent.builder().status(ContentStatus.DRAFT).build();
        when(contents.findByIdAndTenantId("article", "tenant")).thenReturn(Optional.of(content));

        var error = assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> service.upload("tenant", "article", new MockMultipartFile("file", "invoice.pdf.exe", null,
                        new byte[]{1, 2, 3})));

        assertEquals(415, error.getStatusCode().value());
        verifyNoInteractions(storage);
    }

    @Test
    void signsOnlySavedAndLinkedAttachmentFromCorrectArticleAndTenant() {
        var content = KnowledgeContent.builder().body("[Report](" + REF + ")").build();
        var asset = MediaAsset.builder().tenantId("tenant").s3Key(KEY).build();
        when(contents.findByIdAndTenantId("article", "tenant")).thenReturn(Optional.of(content));
        when(links.findByContentIdAndAsset_Id("article", "asset")).thenReturn(Optional.of(
                ContentMedia.builder().asset(asset).sourceLocator("report.xlsx").build()));
        var request = new StorageServiceClient.KnowledgeAttachmentReadRequest("tenant", "article", KEY, "report.xlsx");
        var signed = mock(KnowledgePdfReadResponse.class);
        when(storage.readKnowledgeAttachment("test-internal-token", request)).thenReturn(signed);

        assertSame(signed, service.downloadUrl("tenant", "article", "asset"));
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> service.downloadUrl("other", "article", "asset")).getStatusCode().value());
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> service.downloadUrl("tenant", "wrong-article", "asset")).getStatusCode().value());
        content.setBody("Removed the attachment");
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> service.downloadUrl("tenant", "article", "asset")).getStatusCode().value());
        verify(storage, times(1)).readKnowledgeAttachment(anyString(), any());
    }

    @Test
    void videoRequiresVerificationThenSavedReferenceAndMatchingScope() {
        var content = KnowledgeContent.builder().status(ContentStatus.DRAFT).body("```video\nasset:video\n```").build();
        var asset = MediaAsset.builder().tenantId("tenant").s3Key(KEY).contentType("video/mp4").byteSize(100).build();
        when(contents.findByIdAndTenantId("article", "tenant")).thenReturn(Optional.of(content));
        when(assets.lockByIdAndTenantId("video", "tenant")).thenReturn(Optional.of(asset));
        var request = new StorageServiceClient.KnowledgeVideoRequest("tenant", "article", KEY, 100);
        assertThrows(ResponseStatusException.class, () -> service.completeVideo("tenant", "article", "video"));
        verify(links, never()).save(any());
        assertThrows(ResponseStatusException.class, () -> service.videoUrl("tenant", "article", "video"));
        when(storage.verifyKnowledgeVideo("test-internal-token", request)).thenReturn(true);
        assertEquals("asset:video", service.completeVideo("tenant", "article", "video"));
        verify(links).save(argThat(link -> link.getAsset() == asset && link.getContent() == content));
        when(links.findByContentIdAndAsset_Id("article", "video")).thenReturn(Optional.of(
                ContentMedia.builder().asset(asset).build()));
        var signed = mock(KnowledgePdfReadResponse.class);
        when(storage.readKnowledgeVideo("test-internal-token", request)).thenReturn(signed);
        assertSame(signed, service.videoUrl("tenant", "article", "video"));
        assertThrows(ResponseStatusException.class, () -> service.videoUrl("other", "article", "video"));
        content.setBody("asset:video");
        assertThrows(ResponseStatusException.class, () -> service.videoUrl("tenant", "article", "video"));
        verify(storage, times(1)).readKnowledgeVideo(anyString(), any());
    }

    @Test
    void cleanupUsesScopedEndpointRatherThanGenericDelete() {
        service.delete(MediaAsset.builder().tenantId("tenant").s3Key(KEY).build());
        verify(storage).deleteKnowledgeAttachment("test-internal-token", "tenant", "article", KEY);
        verifyNoMoreInteractions(storage);
    }
}
