package iuh.fit.knowledgeservice.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.knowledgeservice.dto.request.CreateGapSuggestionRequest;
import iuh.fit.knowledgeservice.dto.request.MergeGapSuggestionRequest;
import iuh.fit.knowledgeservice.dto.response.ContentResponse;
import iuh.fit.knowledgeservice.dto.response.GapSuggestionResponse;
import iuh.fit.knowledgeservice.model.ContentGapSuggestion;
import iuh.fit.knowledgeservice.model.GapSuggestionStatus;
import iuh.fit.knowledgeservice.repository.ContentGapSuggestionRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// Epic 3 -- knowledge-epic34-ai-persistence-plan-v0.1.md §3. sample_queries
// lưu dạng JSON string trong cột TEXT (knowledge-schema-v0.1.md §3.1) --
// service này là nơi duy nhất (de)serialize, controller/ai-service chỉ thấy
// List<String> qua DTO.
@Service
public class KnowledgeGapSuggestionService {
    static final int MAX_SAMPLE_QUERIES = 10;
    static final int MAX_CONVERSATION_IDS = 50;

    private final ContentGapSuggestionRepository repository;
    private final KnowledgeContentRepository contentRepository;
    private final KnowledgeContentService contentService;
    // spring-boot-starter-webmvc ở phiên bản Spring Boot này auto-config
    // Jackson 3.x (tools.jackson.*), không tự tạo bean cho
    // com.fasterxml.jackson.databind.ObjectMapper (Jackson 2.x) -- tự khởi
    // tạo trực tiếp, đúng cách api-gateway/AuthorizationFilter.java đã làm
    // (`new ObjectMapper()`), không dựa vào autowire.
    private final ObjectMapper objectMapper = new ObjectMapper();

    public KnowledgeGapSuggestionService(ContentGapSuggestionRepository repository,
            KnowledgeContentRepository contentRepository, KnowledgeContentService contentService) {
        this.repository = repository;
        this.contentRepository = contentRepository;
        this.contentService = contentService;
    }

    @Transactional
    public GapSuggestionResponse createSuggestion(String tenantId, CreateGapSuggestionRequest request) {
        List<String> samples = mergeUnique(List.of(), request.getSampleQueries(), MAX_SAMPLE_QUERIES, true);
        int questionCount = positiveOr(request.getQuestionCount(),
                positiveOr(request.getImpactScore(), Math.max(1, samples.size())));
        ContentGapSuggestion suggestion = ContentGapSuggestion.builder()
                .tenantId(tenantId)
                .suggestedTopic(request.getSuggestedTopic())
                .sampleQueries(writeJson(samples))
                .questionCount(questionCount)
                .impactScore(GapImpactScore.base(questionCount))
                .conversationIds(writeJson(
                        mergeUnique(List.of(), request.getConversationIds(), MAX_CONVERSATION_IDS, false)))
                .build();
        return toResponse(repository.save(suggestion));
    }

    // GĐ3 -- gộp cụm câu hỏi mới vào gợi ý NEW cùng chủ đề. Chỉ NEW: gợi ý đã
    // DISMISSED thì ai-service tự bỏ qua, đã PROMOTED thì phải tạo gợi ý mới.
    @Transactional
    public GapSuggestionResponse mergeSuggestion(String tenantId, String id, MergeGapSuggestionRequest request) {
        ContentGapSuggestion suggestion = repository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Gap suggestion not found: " + id));
        if (suggestion.getStatus() != GapSuggestionStatus.NEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Suggestion is already " + suggestion.getStatus());
        }
        List<String> incoming = request.getSampleQueries() != null ? request.getSampleQueries() : List.of();
        int added = positiveOr(request.getQuestionCount(), Math.max(1, incoming.size()));
        int questionCount = suggestion.getQuestionCount() + added;

        // Câu mới đặt trước để danh sách mẫu luôn có ví dụ gần đây.
        suggestion.setSampleQueries(writeJson(
                mergeUnique(incoming, readJson(suggestion.getSampleQueries()), MAX_SAMPLE_QUERIES, true)));
        suggestion.setConversationIds(writeJson(mergeUnique(
                readJson(suggestion.getConversationIds()), request.getConversationIds(), MAX_CONVERSATION_IDS, false)));
        suggestion.setQuestionCount(questionCount);
        suggestion.setImpactScore(GapImpactScore.base(questionCount));
        suggestion.setLastSeenAt(LocalDateTime.now());
        return toResponse(repository.save(suggestion));
    }

    // status == null → mọi trạng thái (tab "All" ở UI không gửi status). Sắp xếp
    // theo impact hiện tại (đã tính độ gần đây) nên không dựa vào ORDER BY của DB.
    @Transactional(readOnly = true)
    public List<GapSuggestionResponse> listSuggestions(String tenantId, GapSuggestionStatus status) {
        List<ContentGapSuggestion> rows = status != null
                ? repository.findByTenantIdAndStatusOrderByImpactScoreDesc(tenantId, status)
                : repository.findByTenantIdOrderByImpactScoreDesc(tenantId);
        return rows.stream()
                .map(this::toResponse)
                .sorted(Comparator.comparing(GapSuggestionResponse::getImpactScore).reversed()
                        .thenComparing(GapSuggestionResponse::getLastSeenAt,
                                Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    @Transactional
    public GapSuggestionResponse dismissSuggestion(String tenantId, String id) {
        ContentGapSuggestion suggestion = repository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Gap suggestion not found: " + id));
        suggestion.setStatus(GapSuggestionStatus.DISMISSED);
        return toResponse(repository.save(suggestion));
    }

    // GĐ4 -- dismiss nhiều gợi ý một lần; chỉ gợi ý NEW bị đổi, id lạ / khác
    // tenant / đã xử lý thì bỏ qua. Trả số gợi ý thực sự được dismiss.
    @Transactional
    public int bulkDismiss(String tenantId, List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        List<ContentGapSuggestion> rows = repository.findByTenantIdAndIdIn(tenantId, ids).stream()
                .filter(row -> row.getStatus() == GapSuggestionStatus.NEW)
                .toList();
        rows.forEach(row -> row.setStatus(GapSuggestionStatus.DISMISSED));
        repository.saveAll(rows);
        return rows.size();
    }

    // GĐ4 -- đưa gợi ý đã DISMISSED về NEW (bấm nhầm, hoặc chủ đề quay lại).
    @Transactional
    public GapSuggestionResponse restoreSuggestion(String tenantId, String id) {
        ContentGapSuggestion suggestion = repository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Gap suggestion not found: " + id));
        if (suggestion.getStatus() != GapSuggestionStatus.DISMISSED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only dismissed suggestions can be restored (current: " + suggestion.getStatus() + ")");
        }
        suggestion.setStatus(GapSuggestionStatus.NEW);
        return toResponse(repository.save(suggestion));
    }

    @Transactional(readOnly = true)
    public long countSuggestions(String tenantId, GapSuggestionStatus status) {
        return repository.countByTenantIdAndStatus(tenantId, status != null ? status : GapSuggestionStatus.NEW);
    }

    // Epic 3.4 (knowledge-frontend-plan-v0.1.md §1.3) -- tạo KnowledgeContent
    // draft (source=AGENT_ANSWER_PROMOTED, reviewStatus=PENDING_REVIEW) từ 1
    // gợi ý, rồi đánh dấu suggestion PROMOTED, cùng 1 transaction. Chỉ NEW mới
    // promote được -- tránh promote lại (tạo content trùng) một suggestion đã
    // DISMISSED/PROMOTED trước đó.
    @Transactional
    public GapSuggestionResponse promoteSuggestion(String tenantId, String userId, String id, String folderId) {
        ContentGapSuggestion suggestion = repository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Gap suggestion not found: " + id));
        if (suggestion.getStatus() != GapSuggestionStatus.NEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Suggestion is already " + suggestion.getStatus());
        }

        ContentResponse created = contentService.createFromGapSuggestion(
                tenantId, userId, suggestion.getSuggestedTopic(), buildDraftBody(suggestion), folderId);

        suggestion.setStatus(GapSuggestionStatus.PROMOTED);
        // getReferenceById -- chỉ cần khoá ngoại để ghi, không cần nạp cả content
        // vừa tạo (tránh thêm 1 SELECT thừa cho dữ liệu không dùng tới).
        suggestion.setPromotedContent(contentRepository.getReferenceById(created.getId()));
        return toResponse(repository.save(suggestion));
    }

    private String buildDraftBody(ContentGapSuggestion suggestion) {
        StringBuilder body = new StringBuilder();
        body.append("<!-- Draft created from a content gap suggestion — replace this with a real answer. -->\n\n");
        body.append("Customers have been asking about **").append(suggestion.getSuggestedTopic())
                .append("**, for example:\n\n");
        for (String query : readJson(suggestion.getSampleQueries())) {
            body.append("- ").append(query).append('\n');
        }
        return body.toString();
    }

    private GapSuggestionResponse toResponse(ContentGapSuggestion suggestion) {
        return GapSuggestionResponse.builder()
                .id(suggestion.getId())
                .tenantId(suggestion.getTenantId())
                .suggestedTopic(suggestion.getSuggestedTopic())
                .sampleQueries(readJson(suggestion.getSampleQueries()))
                .impactScore(GapImpactScore.current(
                        suggestion.getQuestionCount(), suggestion.getLastSeenAt(), LocalDateTime.now()))
                .questionCount(suggestion.getQuestionCount())
                .lastSeenAt(suggestion.getLastSeenAt())
                .conversationIds(readJson(suggestion.getConversationIds()))
                .status(suggestion.getStatus())
                .promotedContentId(suggestion.getPromotedContent() != null
                        ? suggestion.getPromotedContent().getId()
                        : null)
                .detectedAt(suggestion.getDetectedAt())
                .build();
    }

    // Nối `first` rồi `second`, bỏ trùng (so khớp sau trim; câu hỏi so không phân
    // biệt hoa thường), bỏ chuỗi rỗng, giữ tối đa `limit` phần tử.
    private static List<String> mergeUnique(List<String> first, List<String> second, int limit,
            boolean ignoreCase) {
        Map<String, String> unique = new LinkedHashMap<>();
        List<List<String>> sources = new ArrayList<>();
        sources.add(first != null ? first : List.of());
        sources.add(second != null ? second : List.of());
        for (List<String> source : sources) {
            for (String value : source) {
                if (value == null || value.isBlank()) {
                    continue;
                }
                String trimmed = value.trim();
                String key = ignoreCase ? trimmed.toLowerCase(Locale.ROOT) : trimmed;
                unique.putIfAbsent(key, trimmed);
                if (unique.size() >= limit) {
                    return new ArrayList<>(unique.values());
                }
            }
        }
        return new ArrayList<>(unique.values());
    }

    private static int positiveOr(Integer value, int fallback) {
        return value != null && value > 0 ? value : fallback;
    }

    private String writeJson(List<String> value) {
        try {
            return objectMapper.writeValueAsString(value != null ? value : List.of());
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid sampleQueries", e);
        }
    }

    private List<String> readJson(String raw) {
        try {
            return objectMapper.readValue(raw, new TypeReference<List<String>>() {});
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }
}
