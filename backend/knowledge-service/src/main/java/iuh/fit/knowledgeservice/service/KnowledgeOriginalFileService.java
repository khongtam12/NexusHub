package iuh.fit.knowledgeservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import iuh.fit.knowledgeservice.service.crawl.SafeHttpFetcher;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class KnowledgeOriginalFileService {
    private static final String PDF_CONTENT_TYPE = "application/pdf";

    private final KnowledgeContentRepository contentRepository;
    private final KnowledgeSourceRepository sourceRepository;
    private final SafeHttpFetcher fetcher;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Transactional(readOnly = true)
    public OriginalKnowledgeFile download(String tenantId, String contentId) {
        KnowledgeContent content = contentRepository.findByIdAndTenantId(contentId, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Content not found"));
        if (content.getSourceId() == null || content.getSourceId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Original file is not available");
        }

        KnowledgeSource source = sourceRepository.findByIdAndTenantId(content.getSourceId(), tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Source not found"));
        if (source.getConnectorKind() != ConnectorKind.PDF_UPLOAD) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Source is not a PDF upload");
        }

        try {
            String fileUrl = objectMapper.readTree(source.getConfig()).path("fileUrl").asText(null);
            if (fileUrl == null || fileUrl.isBlank()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Original PDF URL is missing");
            }
            SafeHttpFetcher.FetchResult result = fetcher.fetch(fileUrl);
            String contentType = normalizeContentType(result.getContentType());
            if (!PDF_CONTENT_TYPE.equals(contentType)) {
                throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                        "Original source is not a PDF");
            }
            return new OriginalKnowledgeFile(result.getBody(), contentType, pdfFileName(content.getTitle()));
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Original PDF download was interrupted", exception);
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Could not download the original PDF", exception);
        }
    }

    private static String normalizeContentType(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return value.split(";", 2)[0].trim().toLowerCase();
    }

    private static String pdfFileName(String title) {
        String safeTitle = title == null || title.isBlank() ? "knowledge-document" : title.trim();
        return safeTitle.toLowerCase().endsWith(".pdf") ? safeTitle : safeTitle + ".pdf";
    }
}
