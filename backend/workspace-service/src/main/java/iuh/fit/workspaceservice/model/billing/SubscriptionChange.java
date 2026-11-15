package iuh.fit.workspaceservice.model.billing;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "subscription_change", indexes = {
        @Index(name = "idx_subscription_change_due", columnList = "status,effective_at"),
        @Index(name = "idx_subscription_change_subscription", columnList = "tenant_subscription_id,requested_at")
})
public class SubscriptionChange {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_subscription_id", nullable = false, updatable = false)
    private TenantSubscription tenantSubscription;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "target_plan_version_id", nullable = false, updatable = false)
    private PlanVersion targetPlanVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_billing_cycle", nullable = false, length = 16)
    private BillingCycle targetBillingCycle;

    @Enumerated(EnumType.STRING)
    @Column(name = "change_type", nullable = false, length = 32)
    private SubscriptionChangeType changeType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private SubscriptionChangeStatus status;

    @Column(name = "effective_at", nullable = false)
    private LocalDateTime effectiveAt;

    @Column(name = "requested_by", nullable = false, length = 64)
    private String requestedByUserId;

    @Column(name = "requested_at", nullable = false, updatable = false)
    private LocalDateTime requestedAt;

    @Column(name = "failure_reason", length = 1000)
    private String failureReason;

    @Version
    private Long entityVersion;

    @PrePersist
    void onCreate() {
        if (requestedAt == null) requestedAt = LocalDateTime.now(ZoneOffset.UTC);
    }
}
