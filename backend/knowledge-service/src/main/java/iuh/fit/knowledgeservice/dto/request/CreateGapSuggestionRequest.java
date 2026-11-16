package iuh.fit.knowledgeservice.dto.request;

import lombok.*;

import java.util.List;

// knowledge-epic34-ai-persistence-plan-v0.1.md §5 mục 6 -- ai-service (job
// Epic 3, oracle test) gọi endpoint nội bộ này để ghi kết quả. Từ GĐ3
// (docs/knowledge-completion-plan.md) impact do knowledge-service tự tính từ
// questionCount; impactScore chỉ còn để tương thích ngược khi thiếu questionCount.
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateGapSuggestionRequest {
    private String suggestedTopic;
    private List<String> sampleQueries;
    private Integer impactScore;
    private Integer questionCount;
    private List<String> conversationIds;
}
