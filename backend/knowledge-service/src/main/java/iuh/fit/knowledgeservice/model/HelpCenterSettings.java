package iuh.fit.knowledgeservice.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

// Help Center admin (rut gon) -- knowledge-helpcenter-admin-plan-v0.1.md §3.3.
// Dung 1 row/tenant thay vi bang key-value chung: 1 tenant chi can dung 1 bo
// gia tri, khong can tinh linh hoat cua key-value.
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "help_center_settings", uniqueConstraints = {
        @UniqueConstraint(name = "uk_helpcenter_settings_tenant", columnNames = "tenant_id")
})
public class HelpCenterSettings {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "site_name", nullable = false)
    private String siteName;

    private String tagline;

    @Column(name = "logo_url", length = 500)
    private String logoUrl;

    @Column(name = "primary_color", nullable = false, length = 7)
    private String primaryColor;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "updated_by")
    private String updatedBy;

    @PrePersist
    @PreUpdate
    protected void onSave() {
        this.updatedAt = LocalDateTime.now();
    }
}
