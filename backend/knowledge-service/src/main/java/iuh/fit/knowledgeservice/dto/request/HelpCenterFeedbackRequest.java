package iuh.fit.knowledgeservice.dto.request;

import lombok.*;

// docs/knowledge-completion-plan.md GĐ6 -- 👍/👎 ẩn danh cuối bài Help Center.
// visitorId là chuỗi ngẫu nhiên trình duyệt tự sinh và giữ lại, dùng để mỗi khách chỉ có một phiếu.
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HelpCenterFeedbackRequest {
    private String visitorId;
    private Boolean helpful;
}
