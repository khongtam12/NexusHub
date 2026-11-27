package iuh.fit.knowledgeservice.dto.request;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PromoteGapSuggestionRequest {
    private String folderId;
}
