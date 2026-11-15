package iuh.fit.workspaceservice.model.billing;

import jakarta.persistence.*;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "feature_definition", uniqueConstraints =
        @UniqueConstraint(name = "uk_feature_definition_key", columnNames = "feature_key"))
public class FeatureDefinition {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @Column(name = "feature_key", nullable = false, length = 100)
    private String featureKey;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    @Column(length = 1000)
    private String description;

    @Column(name = "owning_service", nullable = false, length = 100)
    private String owningService;

    @Builder.Default
    @Column(nullable = false)
    private boolean active = true;
}
