package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GithubConnectionResponse {
    private boolean connected;
    private String connectionId;
    private String githubAccountLogin;
    private String connectedBy;
    private LocalDateTime connectedAt;
}
