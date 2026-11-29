package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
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
    private final KnowledgePdfStorage pdfStorage;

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

        return new OriginalKnowledgeFile(pdfStorage.read(tenantId, source.getConfig()),
                PDF_CONTENT_TYPE, pdfFileName(content.getTitle()));
    }

    private static String pdfFileName(String title) {
        String safeTitle = title == null || title.isBlank() ? "knowledge-document" : title.trim();
        return safeTitle.toLowerCase().endsWith(".pdf") ? safeTitle : safeTitle + ".pdf";
    }
}
