package iuh.fit.workspaceservice.model.billing;

import iuh.fit.workspaceservice.model.Tenant;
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
@Table(name = "billing_order", uniqueConstraints = {
        @UniqueConstraint(name = "uk_billing_order_number", columnNames = "order_number"),
        @UniqueConstraint(name = "uk_billing_order_idempotency", columnNames = {"tenant_id", "idempotency_key"})
}, indexes = {
        @Index(name = "idx_billing_order_tenant_created", columnList = "tenant_id,created_at"),
        @Index(name = "idx_billing_order_status_expires", columnList = "status,expires_at")
})
public class BillingOrder {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false, updatable = false)
    private Tenant tenant;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_subscription_id", nullable = false, updatable = false)
    private TenantSubscription tenantSubscription;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "target_plan_version_id", nullable = false, updatable = false)
    private PlanVersion targetPlanVersion;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_price_id", nullable = false, updatable = false)
    private PlanPrice planPrice;

    @Column(name = "order_number", nullable = false, length = 40)
    private String orderNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "order_type", nullable = false, length = 32)
    private BillingOrderType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private BillingOrderStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "billing_cycle", nullable = false, length = 16)
    private BillingCycle billingCycle;

    @Column(name = "subtotal_minor", nullable = false)
    private Long subtotalMinor;

    @Builder.Default
    @Column(name = "discount_minor", nullable = false)
    private Long discountMinor = 0L;

    @Builder.Default
    @Column(name = "tax_minor", nullable = false)
    private Long taxMinor = 0L;

    @Column(name = "total_minor", nullable = false)
    private Long totalMinor;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "plan_code_snapshot", nullable = false, length = 64)
    private String planCodeSnapshot;

    @Column(name = "plan_name_snapshot", nullable = false, length = 160)
    private String planNameSnapshot;

    @Column(name = "plan_version_snapshot", nullable = false)
    private Integer planVersionSnapshot;

    @Column(name = "price_snapshot_minor", nullable = false)
    private Long priceSnapshotMinor;

    @Column(name = "idempotency_key", nullable = false, length = 100)
    private String idempotencyKey;

    @Column(name = "requested_by_user_id", nullable = false, length = 64)
    private String requestedByUserId;

    @Column(name = "requested_by_agent_id", length = 64)
    private String requestedByAgentId;

    @Column(name = "renew_early", nullable = false)
    private boolean renewEarly;

    @Column(name = "apply_immediately", nullable = false)
    private boolean applyImmediately;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Column(name = "canceled_at")
    private LocalDateTime canceledAt;

    @Column(name = "fulfilled_at")
    private LocalDateTime fulfilledAt;

    @Column(name = "fulfillment_error", length = 1000)
    private String fulfillmentError;

    @Column(name = "public_error_code", length = 64)
    private String publicErrorCode;

    @Column(name = "internal_diagnostic", columnDefinition = "TEXT")
    private String internalDiagnostic;

    @Version
    private Long entityVersion;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (createdAt == null) createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now(ZoneOffset.UTC);
    }
}
