package iuh.fit.knowledgeservice.dto.request;

import lombok.*;

import java.util.List;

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
