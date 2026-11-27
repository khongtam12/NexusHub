package iuh.fit.workspaceservice.model.billing;

import jakarta.persistence.*;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "plan_quota_limit", uniqueConstraints =
        @UniqueConstraint(name = "uk_plan_quota_limit",
                columnNames = {"plan_version_id", "quota_definition_id"}))
public class PlanQuotaLimit {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_version_id", nullable = false)
    private PlanVersion planVersion;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "quota_definition_id", nullable = false)
    private QuotaDefinition quota;

    @Column(name = "limit_value")
    private Long limitValue;

    @Builder.Default
    @Column(nullable = false)
    private boolean unlimited = false;
}
