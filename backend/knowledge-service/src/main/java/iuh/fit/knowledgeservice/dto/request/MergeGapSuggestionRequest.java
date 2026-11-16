package iuh.fit.knowledgeservice.dto.request;

import lombok.*;

import java.util.List;

// docs/knowledge-completion-plan.md GĐ3 -- ai-service gộp một cụm câu hỏi mới
// vào gợi ý NEW đã có (cùng chủ đề) thay vì tạo bản trùng.
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MergeGapSuggestionRequest {
    private List<String> sampleQueries;
    private List<String> conversationIds;
    private Integer questionCount;
}
