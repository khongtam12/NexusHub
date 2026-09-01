package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

// Giai đoạn B5 (knowledge-b5-github-oauth-connector-plan-v0.1.md) -- URL cài
// đặt GitHub App, đã gắn sẵn state ký (D7). Frontend chỉ cần
// window.location.href = installUrl.
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GithubConnectUrlResponse {
    private String installUrl;
}
