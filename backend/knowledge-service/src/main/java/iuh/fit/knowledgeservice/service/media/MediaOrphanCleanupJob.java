package iuh.fit.knowledgeservice.service.media;

import iuh.fit.knowledgeservice.client.StorageServiceClient;
import iuh.fit.knowledgeservice.model.MediaAsset;
import iuh.fit.knowledgeservice.repository.MediaAssetRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class MediaOrphanCleanupJob {

    private static final int BATCH_SIZE = 200;

    private final MediaAssetRepository assetRepository;
    private final StorageServiceClient storageServiceClient;
    private final KnowledgeArticleAttachments articleAttachments;

    @Value("${app.media.orphan-retention-days:7}")
    private int retentionDays;

    @Scheduled(cron = "${app.media.orphan-cleanup-cron:0 30 3 * * *}")
    @Transactional
    public void cleanupOrphanAssets() {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(retentionDays);
        List<MediaAsset> orphans = assetRepository.findOrphansOlderThan(cutoff, PageRequest.of(0, BATCH_SIZE));
        for (MediaAsset asset : orphans) {
            if (KnowledgeArticleAttachments.isAttachment(asset)) {
                articleAttachments.delete(asset);
            } else {
                storageServiceClient.deleteFile(asset.getS3Key());
            }
            assetRepository.delete(asset);
        }
        if (!orphans.isEmpty()) {
            log.info("Media orphan cleanup done. deleted={}", orphans.size());
        }
    }
}
