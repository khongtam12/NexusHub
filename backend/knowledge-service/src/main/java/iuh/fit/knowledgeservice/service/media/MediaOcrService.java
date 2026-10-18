package iuh.fit.knowledgeservice.service.media;

import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.knowledgeservice.client.StorageServiceClient;
import iuh.fit.knowledgeservice.event.ContentChangedAction;
import iuh.fit.knowledgeservice.event.ContentChangedEvent;
import iuh.fit.knowledgeservice.model.ContentMedia;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.KnowledgeOutboxEvent;
import iuh.fit.knowledgeservice.model.MediaAsset;
import iuh.fit.knowledgeservice.model.OcrStatus;
import iuh.fit.knowledgeservice.model.OutboxStatus;
import iuh.fit.knowledgeservice.repository.ContentMediaRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeOutboxEventRepository;
import iuh.fit.knowledgeservice.repository.MediaAssetRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class MediaOcrService {
    private final MediaAssetRepository assetRepository;
    private final ContentMediaRepository contentMediaRepository;
    private final KnowledgeOutboxEventRepository outboxRepository;
    private final StorageServiceClient storageServiceClient;
    private final OcrClient ocrClient;
    // Spring Boot 4 configures Jackson 3 by default, while the outbox payload
    // deliberately uses the existing Jackson 2 API used by this service.
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${app.ocr.min-confidence:0.80}")
    private double minConfidence;

    @Transactional
    public void process(MediaAsset asset) {
        if (!ocrClient.isConfigured()) {
            asset.setOcrStatus(OcrStatus.NEEDS_REVIEW);
            asset.setOcrError("OCR provider is not configured");
            assetRepository.save(asset);
            return;
        }
        asset.setOcrStatus(OcrStatus.PROCESSING);
        assetRepository.save(asset);
        try {
            byte[] imageBytes = storageServiceClient.downloadFile(asset.getS3Key());
            OcrResult result = ocrClient.extract(imageBytes, asset.getContentType());
            asset.setOcrText(result.text());
            asset.setOcrConfidence(result.confidence());
            asset.setOcrLanguage(result.language());
            asset.setOcrError(null);
            if (result.text() == null || result.text().isBlank() || result.confidence() == null
                    || result.confidence() < minConfidence) {
                asset.setOcrStatus(OcrStatus.NEEDS_REVIEW);
            } else {
                asset.setOcrStatus(OcrStatus.COMPLETED);
                publishAffectedContents(asset);
            }
            assetRepository.save(asset);
        } catch (Exception ex) {
            asset.setOcrStatus(OcrStatus.FAILED);
            asset.setOcrError(ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
            assetRepository.save(asset);
            log.warn("OCR failed for asset={}: {}", asset.getId(), asset.getOcrError());
        }
    }

    private void publishAffectedContents(MediaAsset asset) {
        List<ContentMedia> links = contentMediaRepository.findByAsset_Id(asset.getId());
        for (ContentMedia link : links) {
            KnowledgeContent content = link.getContent();
            if (content.getStatus() != ContentStatus.PUBLISHED) {
                continue;
            }
            ContentChangedEvent event = ContentChangedEvent.builder()
                    .contentId(content.getId())
                    .tenantId(content.getTenantId())
                    .action(ContentChangedAction.PUBLISHED)
                    .finEnabled(content.isFinEnabled())
                    .copilotEnabled(content.isCopilotEnabled())
                    .build();
            try {
                outboxRepository.save(KnowledgeOutboxEvent.builder()
                        .tenantId(content.getTenantId())
                        .aggregateId(content.getId())
                        .eventType("OCR_COMPLETED")
                        .payload(objectMapper.writeValueAsString(event))
                        .status(OutboxStatus.PENDING)
                        .build());
            } catch (Exception ex) {
                throw new IllegalStateException("Cannot enqueue OCR reindex event", ex);
            }
        }
    }
}
