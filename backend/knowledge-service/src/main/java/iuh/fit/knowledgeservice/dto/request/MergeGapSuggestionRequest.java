package iuh.fit.knowledgeservice.dto.request;

import lombok.*;

import java.util.List;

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
