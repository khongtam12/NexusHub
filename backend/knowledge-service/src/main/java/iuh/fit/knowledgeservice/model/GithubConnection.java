package iuh.fit.knowledgeservice.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

// Giai đoạn B5 (knowledge-b5-github-oauth-connector-plan-v0.1.md §3, D2/D3) --
// 1 row/tenant (unique tenant_id), KHÔNG lưu bí mật nào. installationId
// KHÔNG phải token -- chỉ là ID cài đặt GitHub App, dùng cùng với
// GITHUB_APP_PRIVATE_KEY (biến môi trường, secret CỦA APP chứ không phải
// per-tenant) để tạo installation access token MỚI mỗi lần cần (xem
// GithubAppAuth). Không có cột nào cần mã hoá at-rest.
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "github_connections", uniqueConstraints = {
        @UniqueConstraint(name = "uk_github_connections_tenant", columnNames = "tenant_id")
})
public class GithubConnection {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "installation_id", nullable = false)
    private String installationId;


    @Column(name = "github_account_login", nullable = false)
    private String githubAccountLogin;

    @Column(name = "connected_by", nullable = false)
    private String connectedBy;

    @Column(name = "connected_at", nullable = false)
    private LocalDateTime connectedAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;


    @PrePersist
    @PreUpdate
    protected void onSave() {
        this.updatedAt = LocalDateTime.now();
    }
}
