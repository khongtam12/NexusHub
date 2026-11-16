package iuh.fit.knowledgeservice.dto.request;

import lombok.*;

// docs/knowledge-completion-plan.md GĐ4 -- chọn folder đích cho draft tạo từ
// gợi ý; null = gốc (không folder), giữ hành vi cũ khi không gửi body.
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PromoteGapSuggestionRequest {
    private String folderId;
}
