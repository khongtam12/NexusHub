package iuh.fit.knowledgeservice.dto.response;

import iuh.fit.knowledgeservice.model.HelpCenterFeedbackReason;
import lombok.*;

import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HelpCenterArticleFeedbackResponse {
    private String contentId;
    private long notHelpfulCount;
    private List<ReasonCount> reasons;
    private List<Comment> comments;

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ReasonCount {
        private HelpCenterFeedbackReason reason;
        private long count;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Comment {
        private HelpCenterFeedbackReason reason;
        private String comment;
        private LocalDateTime submittedAt;
    }
}
