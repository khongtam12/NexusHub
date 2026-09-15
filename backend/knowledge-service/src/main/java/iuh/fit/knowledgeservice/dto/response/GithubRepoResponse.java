package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GithubRepoResponse {
    private String owner;
    private String name;
    private String defaultBranch;
    private boolean privateRepo;
}
