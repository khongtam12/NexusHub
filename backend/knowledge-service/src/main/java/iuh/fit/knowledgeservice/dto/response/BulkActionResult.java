package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

import java.util.List;

// knowledge-api-contract-v0.1.md §2 -- best-effort per-id, không
// all-or-nothing: 1 id lỗi không chặn các id còn lại.
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BulkActionResult {
    private List<String> succeeded;
    private List<FailedItem> failed;

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FailedItem {
        private String id;
        private String reason;
    }
}
