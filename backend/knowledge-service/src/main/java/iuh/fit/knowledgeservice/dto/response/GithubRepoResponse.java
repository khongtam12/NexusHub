package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

// Giai đoạn B5 (knowledge-b5-github-oauth-connector-plan-v0.1.md, D8) -- 1
// repo trong danh sách để người dùng chọn, đúng những repo App ĐÃ được cấp
// quyền (GET /installation/repositories), không phải toàn bộ tài khoản.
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
