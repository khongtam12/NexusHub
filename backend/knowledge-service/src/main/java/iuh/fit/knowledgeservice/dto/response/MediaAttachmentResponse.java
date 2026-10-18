package iuh.fit.knowledgeservice.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/** Metadata only; AI services receive no storage credential or binary payload. */
@Getter
@Builder
@AllArgsConstructor
public class MediaAttachmentResponse {
    private final String id;
    private final String fileName;
    private final String contentType;
    private final String url;
    private final Integer pageNumber;
    private final Integer displayOrder;
    private final String sourceLocator;
    private final String extractionStatus;
    private final String ocrText;
    private final Double ocrConfidence;
    private final String ocrLanguage;
}
