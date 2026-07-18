package iuh.fit.workspaceservice.model;

import iuh.fit.workspaceservice.model.Tenant;
import jakarta.persistence.*;
import lombok.*;

import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(
        name = "tenant_domain",
        uniqueConstraints = {
                @UniqueConstraint(columnNames = "domain")
        }
)
public class TenantDomain {

    @Id
    private String id;

    @Column(nullable = false, unique = true)
    private String domain;

    @Column(nullable = false)
    private Boolean isCustom;

    @Column(nullable = false)
    private Boolean isVerified;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;
}