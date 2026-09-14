package iuh.fit.knowledgeservice.dto.request;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GithubCallbackRequest {
    private String installationId;
    private String state;
}
