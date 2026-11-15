package iuh.fit.workspaceservice.model.billing;

import jakarta.persistence.*;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "plan_feature_grant", uniqueConstraints =
        @UniqueConstraint(name = "uk_plan_feature_grant",
                columnNames = {"plan_version_id", "feature_definition_id"}))
public class PlanFeatureGrant {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_version_id", nullable = false)
    private PlanVersion planVersion;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "feature_definition_id", nullable = false)
    private FeatureDefinition feature;

    @Column(nullable = false)
    private boolean enabled;
}
