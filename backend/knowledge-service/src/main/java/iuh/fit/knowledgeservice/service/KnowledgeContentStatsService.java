package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.response.ContentCountResponse;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.repository.ContentCountProjection;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

// B1.1 (knowledge-b1-backend-prep-plan-v0.1.md §3) -- tách riêng khỏi
// KnowledgeContentService (đủ lớn rồi): service này CHỈ đọc, không write,
// dùng riêng cho trang Sources (F2) đếm thẻ theo (loại x nguồn gốc).
@Service
public class KnowledgeContentStatsService {
    private final KnowledgeContentRepository contentRepository;
    private final KnowledgeSourceRepository sourceRepository;

    public KnowledgeContentStatsService(KnowledgeContentRepository contentRepository,
            KnowledgeSourceRepository sourceRepository) {
        this.contentRepository = contentRepository;
        this.sourceRepository = sourceRepository;
    }

    @Transactional(readOnly = true)
    public List<ContentCountResponse> contentCounts(String tenantId) {
        List<ContentCountProjection> rows = contentRepository.countByTypeAndSource(tenantId);
        Map<String, KnowledgeSource> sourcesById = sourceRepository.findByTenantId(tenantId).stream()
                .collect(Collectors.toMap(KnowledgeSource::getId, Function.identity()));

        return rows.stream().map(row -> {
            KnowledgeSource source = row.getSourceId() != null ? sourcesById.get(row.getSourceId()) : null;
            return ContentCountResponse.builder()
                    .type(row.getType())
                    .origin(row.getSourceId() != null ? "IMPORT" : "MANUAL")
                    .sourceId(row.getSourceId())
                    .sourceName(source != null ? source.getName() : null)
                    .connectorKind(source != null ? source.getConnectorKind() : null)
                    .totalActive(row.getTotalActive())
                    .finCount(row.getFinCount())
                    .copilotCount(row.getCopilotCount())
                    .helpcenterCount(row.getHelpcenterCount())
                    .build();
        }).toList();
    }
}
