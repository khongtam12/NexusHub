package iuh.fit.workspaceservice.model.billing;

import jakarta.persistence.*;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "quota_definition", uniqueConstraints =
        @UniqueConstraint(name = "uk_quota_definition_key", columnNames = "quota_key"))
public class QuotaDefinition {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @Column(name = "quota_key", nullable = false, length = 100)
    private String quotaKey;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    @Column(nullable = false, length = 32)
    private String unit;

    @Column(name = "owning_service", nullable = false, length = 100)
    private String owningService;
}
