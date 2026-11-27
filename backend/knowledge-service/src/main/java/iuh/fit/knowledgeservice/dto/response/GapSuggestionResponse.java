package iuh.fit.knowledgeservice.dto.response;

import iuh.fit.knowledgeservice.model.GapSuggestionStatus;
import lombok.*;

import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GapSuggestionResponse {
    private String id;
    private String tenantId;
    private String suggestedTopic;
    private List<String> sampleQueries;
    private Integer impactScore;
    private GapSuggestionStatus status;
    private String promotedContentId;
    private LocalDateTime detectedAt;
    private Integer questionCount;
    private Integer askedSinceDismissed;
    private LocalDateTime lastSeenAt;
    private List<String> conversationIds;
}
