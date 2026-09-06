package iuh.fit.knowledgeservice.service.media;

import iuh.fit.knowledgeservice.model.ContentMedia;
import iuh.fit.knowledgeservice.model.MediaAsset;
import iuh.fit.knowledgeservice.repository.ContentMediaRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.MediaAssetRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class MediaAssetRepositoryIT {

    @Autowired
    private MediaAssetRepository assetRepository;
    @Autowired
    private ContentMediaRepository contentMediaRepository;
    @Autowired
    private KnowledgeContentRepository contentRepository;

    private final Set<String> createdAssetIds = new LinkedHashSet<>();
    private final Set<String> createdLinkIds = new LinkedHashSet<>();

    @AfterEach
    void cleanup() {
        createdLinkIds.forEach(contentMediaRepository::deleteById);
        createdAssetIds.forEach(assetRepository::deleteById);
    }

    private MediaAsset persistAsset(LocalDateTime createdAt) {
        MediaAsset asset = assetRepository.save(MediaAsset.builder()
                .tenantId("it-tenant-" + UUID.randomUUID())
                .sha256(UUID.randomUUID().toString().replace("-", "").repeat(2).substring(0, 64))
                .s3Key("knowledge/it/" + UUID.randomUUID() + ".png")
                .publicUrl("https://s3.example.com/" + UUID.randomUUID() + ".png")
                .contentType("image/png")
                .byteSize(1024)
                .createdAt(createdAt)
                .build());
        createdAssetIds.add(asset.getId());
        return asset;
    }

    @Test
    void findOrphansOlderThan_returnsOnlyUnreferencedAssetsPastRetention() {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(7);

        MediaAsset orphanOldEnough = persistAsset(LocalDateTime.now().minusDays(10));

        MediaAsset stillLinked = persistAsset(LocalDateTime.now().minusDays(10));
        ContentMedia link = contentMediaRepository.save(ContentMedia.builder()
                .content(contentRepository.getReferenceById("it-content-" + UUID.randomUUID()))
                .assetId(stillLinked.getId())
                .build());
        createdLinkIds.add(link.getId());

        MediaAsset tooRecent = persistAsset(LocalDateTime.now().minusHours(1));

        List<MediaAsset> orphans = assetRepository.findOrphansOlderThan(cutoff, PageRequest.of(0, 500));
        Set<String> orphanIds = orphans.stream().map(MediaAsset::getId).collect(java.util.stream.Collectors.toSet());

        assertTrue(orphanIds.contains(orphanOldEnough.getId()),
                "asset không còn ref, quá hạn retention phải được coi là mồ côi");
        assertFalse(orphanIds.contains(stillLinked.getId()),
                "asset còn content_media tham chiếu KHÔNG được coi là mồ côi dù đã cũ");
        assertFalse(orphanIds.contains(tooRecent.getId()),
                "asset mới tạo (trong thời gian ân hạn) KHÔNG được coi là mồ côi dù chưa có ref");
    }
}
