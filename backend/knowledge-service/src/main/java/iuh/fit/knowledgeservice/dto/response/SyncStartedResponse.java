package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SyncStartedResponse {
    private String runId;
    private String message;
}
