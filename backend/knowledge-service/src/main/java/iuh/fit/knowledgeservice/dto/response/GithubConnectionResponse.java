package iuh.fit.knowledgeservice.dto.response;

import lombok.*;

import java.time.LocalDateTime;

// Giai đoạn B5 (knowledge-b5-github-oauth-connector-plan-v0.1.md) -- trạng
// thái kết nối GitHub App hiện tại của tenant. connected=false thì các field
// còn lại đều null -- trang admin dùng để hiện "Connected as X" / nút Connect.
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GithubConnectionResponse {
    private boolean connected;
    // Giai đoạn B5 P4 -- frontend cần giá trị NÀY để đặt vào
    // GithubConfig.connectionId lúc tạo source (repo picker), không phải tự
    // bịa 1 chuỗi tuỳ ý. Backend không thật sự validate connectionId khớp
    // đúng row (D2: 1 connection/tenant, tra theo tenantId) nhưng để đúng ý
    // nghĩa "đây là ID của connection" thay vì cờ boolean nguỵ trang.
    private String connectionId;
    private String githubAccountLogin;
    private String connectedBy;
    private LocalDateTime connectedAt;
}
