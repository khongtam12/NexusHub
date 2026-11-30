package iuh.fit.knowledgeservice.service.media;

import iuh.fit.knowledgeservice.client.StorageServiceClient;
import iuh.fit.knowledgeservice.model.MediaAsset;
import iuh.fit.knowledgeservice.repository.MediaAssetRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MediaOrphanCleanupJobTest {

    @Mock
    private MediaAssetRepository assetRepository;
    @Mock
    private StorageServiceClient storageServiceClient;

    private MediaOrphanCleanupJob job() {
        MediaOrphanCleanupJob job = new MediaOrphanCleanupJob(assetRepository, storageServiceClient,
                org.mockito.Mockito.mock(KnowledgeArticleAttachments.class));
        setRetentionDays(job, 7);
        return job;
    }

    private static void setRetentionDays(MediaOrphanCleanupJob job, int days) {
        try {
            var field = MediaOrphanCleanupJob.class.getDeclaredField("retentionDays");
            field.setAccessible(true);
            field.set(job, days);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void deletesEachOrphanAssetFromS3AndDatabase() {
        MediaAsset orphan1 = MediaAsset.builder().id("a1").s3Key("knowledge/t1/a1.png").build();
        MediaAsset orphan2 = MediaAsset.builder().id("a2").s3Key("knowledge/t1/a2.png").build();
        when(assetRepository.findOrphansOlderThan(any(), any())).thenReturn(List.of(orphan1, orphan2));

        job().cleanupOrphanAssets();

        verify(storageServiceClient).deleteFile("knowledge/t1/a1.png");
        verify(storageServiceClient).deleteFile("knowledge/t1/a2.png");
        verify(assetRepository).delete(orphan1);
        verify(assetRepository).delete(orphan2);
    }

    @Test
    void noOrphans_deletesNothing() {
        when(assetRepository.findOrphansOlderThan(any(), any())).thenReturn(List.of());

        job().cleanupOrphanAssets();

        verify(storageServiceClient, never()).deleteFile(any());
        verify(assetRepository, never()).delete(any());
    }

    @Test
    void usesRetentionDaysToComputeCutoff() {
        when(assetRepository.findOrphansOlderThan(any(), any())).thenReturn(List.of());
        LocalDateTime before = LocalDateTime.now().minusDays(7);

        job().cleanupOrphanAssets();

        ArgumentCaptor<LocalDateTime> cutoffCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(assetRepository).findOrphansOlderThan(cutoffCaptor.capture(), any());
        LocalDateTime after = LocalDateTime.now().minusDays(7);
        assertTrue(!cutoffCaptor.getValue().isBefore(before) && !cutoffCaptor.getValue().isAfter(after),
                "cutoff phải là now() - retentionDays");
    }
}
