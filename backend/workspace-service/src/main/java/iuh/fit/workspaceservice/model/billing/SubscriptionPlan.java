package iuh.fit.workspaceservice.model.billing;

import jakarta.persistence.*;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "subscription_plan", uniqueConstraints =
        @UniqueConstraint(name = "uk_subscription_plan_code", columnNames = "code"))
public class SubscriptionPlan {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @Column(nullable = false, length = 64)
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(length = 1000)
    private String description;

    @Column(name = "tier_rank", nullable = false)
    private Integer tierRank;

    @Builder.Default
    @Column(nullable = false)
    private boolean active = true;
}
