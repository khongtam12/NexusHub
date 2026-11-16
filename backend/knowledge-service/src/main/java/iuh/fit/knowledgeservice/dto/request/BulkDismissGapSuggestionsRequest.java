package iuh.fit.knowledgeservice.dto.request;

import lombok.*;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BulkDismissGapSuggestionsRequest {
    private List<String> ids;
}
