package iuh.fit.knowledgeservice.service.media;

import iuh.fit.knowledgeservice.client.StorageServiceClient;
import iuh.fit.knowledgeservice.client.StorageServiceClient.KnowledgeImageRead;
import iuh.fit.knowledgeservice.client.StorageServiceClient.KnowledgeImageReadRequest;
import iuh.fit.knowledgeservice.model.ContentMedia;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.MediaAsset;
import iuh.fit.knowledgeservice.repository.ContentMediaRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class KnowledgePreviewImagesTest {
    private static final String LINKED = "4714cf3e-35ff-4a3b-a868-379d9b306129";
    private static final String UNLINKED = "e6d82f72-d439-40ea-b826-6243c3db5d17";
    private final KnowledgeContentRepository contents = mock(KnowledgeContentRepository.class);
    private final ContentMediaRepository media = mock(ContentMediaRepository.class);
    private final StorageServiceClient storage = mock(StorageServiceClient.class);
    private static final String IMAGE_KEY = "knowledge/tenant/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.png";
    private final KnowledgePreviewImages preview = new KnowledgePreviewImages(contents, media, storage, "test-token");

    @Test
    void signsOnlyLinkedAssetsUsingTheirDatabaseStorageKeys() {
        var content = KnowledgeContent.builder().build();
        var asset = MediaAsset.builder().id(LINKED).tenantId("tenant").contentType("image/png").s3Key(IMAGE_KEY).build();
        var ids = List.of(LINKED, UNLINKED);
        var expected = new KnowledgeImageRead("https://bucket.test/image.png", Instant.now());
        when(contents.findByIdAndTenantId("content", "tenant")).thenReturn(Optional.of(content));
        when(media.findByContentIdAndAsset_TenantIdAndAsset_IdIn("content", "tenant", ids))
                .thenReturn(List.of(ContentMedia.builder().asset(asset).build()));
        when(storage.createKnowledgeImageReads("test-token", new KnowledgeImageReadRequest("tenant", List.of(IMAGE_KEY))))
                .thenReturn(Map.of(IMAGE_KEY, expected));

        assertEquals(Map.of(LINKED, expected), preview.readUrls("tenant", "content", ids));
        assertTrue(preview.readUrls("tenant", "content", List.of(UNLINKED)).isEmpty());
        verify(storage, times(1)).createKnowledgeImageReads(anyString(), any());
    }

    @Test
    void neverSignsAttachmentKeysEvenWhenTheyAreImages() {
        var content = KnowledgeContent.builder().build();
        var attachment = MediaAsset.builder().id(LINKED).tenantId("tenant").contentType("image/png")
                .s3Key("knowledge-attachments/v2/tenant/content/" + "b".repeat(64)).build();
        when(contents.findByIdAndTenantId("content", "tenant")).thenReturn(Optional.of(content));
        when(media.findByContentIdAndAsset_TenantIdAndAsset_IdIn("content", "tenant", List.of(LINKED)))
                .thenReturn(List.of(ContentMedia.builder().asset(attachment).build()));

        assertTrue(preview.readUrls("tenant", "content", List.of(LINKED)).isEmpty());
        verifyNoInteractions(storage);
    }

    @Test
    void rejectsWrongTenantBeforeQueryingLinksOrCallingStorage() {
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> preview.readUrls("other", "content", List.of(LINKED))).getStatusCode().value());
        verifyNoInteractions(media, storage);
    }

    @Test
    void doesNotAcceptStorageKeysFromTheBrowser() {
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> preview.readUrls("tenant", "content", List.of("knowledge/tenant/image.png"))).getStatusCode().value());
        verifyNoInteractions(contents, media, storage);
    }
}
