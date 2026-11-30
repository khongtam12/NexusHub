package iuh.fit.knowledgeservice.service.media;

import iuh.fit.knowledgeservice.client.StorageServiceClient;
import iuh.fit.knowledgeservice.dto.response.PresignedUrlResponse;
import iuh.fit.knowledgeservice.model.ContentMedia;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.MediaAsset;
import iuh.fit.knowledgeservice.repository.ContentMediaRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentVersionRepository;
import iuh.fit.knowledgeservice.repository.MediaAssetRepository;
import iuh.fit.knowledgeservice.service.crawl.SafeHttpFetcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MediaMirrorServiceTest {

    private static final String TENANT = "tenant-1";
    private static final String SOURCE = "source-1";
    private static final byte[] PNG_BYTES = {1, 2, 3, 4, 5};

    @Mock
    private MediaAssetRepository assetRepository;
    @Mock
    private ContentMediaRepository contentMediaRepository;
    @Mock
    private KnowledgeContentRepository contentRepository;
    @Mock
    private KnowledgeContentVersionRepository versionRepository;
    @Mock
    private ContentVersionMediaService versionMediaService;
    @Mock
    private SafeHttpFetcher fetcher;
    @Mock
    private MediaUploader uploader;
    @Mock
    private StorageServiceClient storageServiceClient;

    private MediaLimits limits;
    private MediaMirrorService service;

    @BeforeEach
    void setUp() {
        limits = new MediaLimits(5L * 1024 * 1024, 30, 100,
                List.of("image/png", "image/jpeg", "image/gif", "image/webp"));
        service = new MediaMirrorService(assetRepository, contentMediaRepository, contentRepository,
                versionRepository, versionMediaService, limits, fetcher, uploader, storageServiceClient,
                org.mockito.Mockito.mock(KnowledgeArticleAttachments.class));
    }

    private static String sha256Hex(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    @Test
    void editorUploadLinksTenantAssetWithoutChangingPublishedSnapshot() throws Exception {
        var content = KnowledgeContent.builder().id("article").tenantId(TENANT).status(ContentStatus.PUBLISHED).build();
        byte[] png = HexFormat.of().parseHex("89504e470d0a1a0a");
        String assetId = "4714cf3e-35ff-4a3b-a868-379d9b306129";
        var asset = MediaAsset.builder().id(assetId).tenantId(TENANT).build();
        when(contentRepository.findByIdAndTenantId("article", TENANT)).thenReturn(Optional.of(content));
        when(assetRepository.findByTenantIdAndSha256(TENANT, sha256Hex(png))).thenReturn(Optional.empty());
        when(assetRepository.save(any())).thenReturn(asset);
        when(assetRepository.getReferenceById(assetId)).thenReturn(asset);
        when(storageServiceClient.getPresignedUrl(anyString(), eq("image/png")))
                .thenReturn(PresignedUrlResponse.builder().uploadUrl("https://s3/upload").build());

        assertEquals("/api/v1/knowledge/media/" + assetId, service.uploadArticleImage(TENANT, "article",
                new MockMultipartFile("file", "diagram.png", "application/octet-stream", png)));
        verify(uploader).putBytes("https://s3/upload", png, "image/png");
        var link = org.mockito.ArgumentCaptor.forClass(ContentMedia.class);
        verify(contentMediaRepository).save(link.capture());
        assertEquals(asset, link.getValue().getAsset());
        assertEquals(content, link.getValue().getContent());
        verifyNoInteractions(versionRepository, versionMediaService);
    }

    @Test
    void editorUploadRejectsWrongTenantAndDisguisedSvg() {
        var file = new MockMultipartFile("file", "attack.png", "image/png", "<svg/>".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> service.uploadArticleImage("other-tenant", "article", file)).getStatusCode().value());
        when(contentRepository.findByIdAndTenantId("article", TENANT))
                .thenReturn(Optional.of(KnowledgeContent.builder().status(ContentStatus.DRAFT).build()));
        assertEquals(415, assertThrows(ResponseStatusException.class,
                () -> service.uploadArticleImage(TENANT, "article", file)).getStatusCode().value());
        verifyNoInteractions(assetRepository, contentMediaRepository, uploader, storageServiceClient);
    }

    @Test
    void rejectsDisallowedContentType() {
        MirroredMedia result = service.mirrorBytes(TENANT, SOURCE, PNG_BYTES, "application/pdf", "ref");

        assertNull(result);
        verifyNoInteractions(uploader, storageServiceClient);
    }

    @Test
    void rejectsSvg() {
        MirroredMedia result = service.mirrorBytes(TENANT, SOURCE, PNG_BYTES, "image/svg+xml", "ref");

        assertNull(result);
        verifyNoInteractions(uploader, storageServiceClient);
    }

    @Test
    void rejectsOversizedImage() {
        byte[] tooBig = new byte[(int) limits.getMaxImageBytes() + 1];
        MirroredMedia result = service.mirrorBytes(TENANT, SOURCE, tooBig, "image/png", "ref");

        assertNull(result);
        verifyNoInteractions(uploader, storageServiceClient);
    }

    @Test
    void dedupesBySha256_uploadsOnlyOnce() throws Exception {
        String sha = sha256Hex(PNG_BYTES);
        when(assetRepository.findByTenantIdAndSha256(TENANT, sha))
                .thenReturn(Optional.empty());
        when(storageServiceClient.getPresignedUrl(anyString(), eq("image/png")))
                .thenReturn(PresignedUrlResponse.builder().uploadUrl("https://s3/upload").fileUrl("https://s3/file.png").build());
        MediaAsset saved = MediaAsset.builder().id("asset-1").tenantId(TENANT).sha256(sha)
                .publicUrl("https://s3/file.png").build();
        when(assetRepository.save(any())).thenReturn(saved);

        MirroredMedia first = service.mirrorBytes(TENANT, SOURCE, PNG_BYTES, "image/png", "ref-1");
        assertEquals("https://s3/file.png", first.getPublicUrl());
        verify(uploader, times(1)).putBytes(eq("https://s3/upload"), eq(PNG_BYTES), eq("image/png"));

        when(assetRepository.findByTenantIdAndSha256(TENANT, sha)).thenReturn(Optional.of(saved));
        MirroredMedia second = service.mirrorBytes(TENANT, SOURCE, PNG_BYTES, "image/png", "ref-2");
        assertEquals("https://s3/file.png", second.getPublicUrl());

        verify(uploader, times(1)).putBytes(anyString(), any(), anyString());
        verify(storageServiceClient, times(1)).getPresignedUrl(anyString(), anyString());
    }

    @Test
    void mirror_blocksInternalAddresses_ssrf() {
        assertThrows(ResponseStatusException.class,
                () -> service.mirror(TENANT, SOURCE, "http://127.0.0.1/logo.png"));
        verifyNoInteractions(fetcher, uploader, storageServiceClient);
    }

    @Test
    void s3KeyMatchesTenantAndSha256() throws Exception {
        String sha = sha256Hex(PNG_BYTES);
        when(assetRepository.findByTenantIdAndSha256(TENANT, sha)).thenReturn(Optional.empty());
        when(storageServiceClient.getPresignedUrl(anyString(), anyString()))
                .thenReturn(PresignedUrlResponse.builder().uploadUrl("https://s3/upload").fileUrl("https://s3/file.png").build());
        when(assetRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        service.mirrorBytes(TENANT, SOURCE, PNG_BYTES, "image/png", "ref");

        verify(storageServiceClient).getPresignedUrl(eq("knowledge/" + TENANT + "/" + sha + ".png"), eq("image/png"));
    }
}
