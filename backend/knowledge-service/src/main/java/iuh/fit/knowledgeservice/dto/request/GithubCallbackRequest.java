package iuh.fit.knowledgeservice.dto.request;

import lombok.*;

// Giai đoạn B5 (knowledge-b5-github-oauth-connector-plan-v0.1.md) -- frontend
// gửi lên sau khi GitHub redirect về trang callback của nó (query params
// installation_id + state), qua apiClient đã xác thực (X-Tenant-Id/
// X-User-Id) -- KHÔNG phải GitHub gọi thẳng backend (xem javadoc
// GithubOAuthStateService).
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GithubCallbackRequest {
    private String installationId;
    private String state;
}
