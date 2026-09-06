package iuh.fit.knowledgeservice.service.media;

import iuh.fit.knowledgeservice.client.StorageServiceClient;
import iuh.fit.knowledgeservice.model.MediaAsset;
import iuh.fit.knowledgeservice.repository.MediaAssetRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest
class MediaMirrorServiceRealStorageIT {

    private static final byte[] TINY_PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");

    @Autowired
    private MediaMirrorService mediaMirrorService;
    @Autowired
    private MediaAssetRepository assetRepository;
    @Autowired
    private StorageServiceClient storageServiceClient;

    private final HttpClient httpClient = HttpClient.newHttpClient();
    private String createdAssetId;

    @AfterEach
    void cleanup() {
        if (createdAssetId == null) {
            return;
        }
        assetRepository.findById(createdAssetId).ifPresent(asset -> {
            storageServiceClient.deleteFile(asset.getS3Key());
            assetRepository.delete(asset);
        });
    }

    @Test
    void mirrorBytes_uploadsToRealS3_thenDeleteRemovesItForReal() throws Exception {
        String tenantId = "it-real-storage-" + UUID.randomUUID();

        MirroredMedia mirrored = mediaMirrorService.mirrorBytes(tenantId, "it-source", TINY_PNG, "image/png",
                "it-real-storage-test");

        assertNotNull(mirrored, "mirrorBytes phải thành công với ảnh PNG hợp lệ, nhỏ hơn hạn mức");
        createdAssetId = mirrored.getAssetId();

        HttpResponse<byte[]> getAfterUpload = httpClient.send(
                HttpRequest.newBuilder(URI.create(mirrored.getPublicUrl())).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());
        assertEquals(200, getAfterUpload.statusCode(), "URL trả về từ mirrorBytes phải tải được thật từ S3");
        assertEquals(TINY_PNG.length, getAfterUpload.body().length, "bytes tải về phải khớp bytes đã upload");

        Optional<MediaAsset> savedAsset = assetRepository.findById(mirrored.getAssetId());
        assertNotNull(savedAsset.orElse(null), "phải có bản ghi MediaAsset tương ứng trong DB");
        storageServiceClient.deleteFile(savedAsset.get().getS3Key());
        assetRepository.delete(savedAsset.get());
        createdAssetId = null;

        HttpResponse<Void> getAfterDelete = httpClient.send(
                HttpRequest.newBuilder(URI.create(mirrored.getPublicUrl())).GET().build(),
                HttpResponse.BodyHandlers.discarding());
        assertNotEquals(200, getAfterDelete.statusCode(), "sau khi xoá, URL không được trả về 200 nữa");
    }
}
