package iuh.fit.knowledgeservice.service.media;

import iuh.fit.knowledgeservice.model.MediaAsset;
import iuh.fit.knowledgeservice.model.OcrStatus;
import iuh.fit.knowledgeservice.repository.MediaAssetRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MediaOcrWorker {
    private final MediaAssetRepository assetRepository;
    private final MediaOcrService mediaOcrService;

    @Scheduled(fixedDelayString = "${app.ocr.poll-ms:10000}")
    public void processPendingAssets() {
        for (MediaAsset asset : assetRepository.findTop20ByOcrStatusAndContentTypeStartingWithOrderByCreatedAtAsc(
                OcrStatus.PENDING, "image/", PageRequest.of(0, 20))) {
            mediaOcrService.process(asset);
        }
    }
}
