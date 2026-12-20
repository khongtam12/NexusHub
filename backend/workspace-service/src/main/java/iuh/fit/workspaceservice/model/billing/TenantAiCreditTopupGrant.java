package iuh.fit.workspaceservice.model.billing;

import iuh.fit.workspaceservice.model.Tenant;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(
        name = "tenant_ai_credit_topup_grant",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_topup_grant_order", columnNames = "topup_order_id")
        },
        indexes = {
                @Index(name = "idx_topup_grant_tenant_period_expires", columnList = "tenant_id, billing_period_start, status, expires_at")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TenantAiCreditTopupGrant {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", insertable = false, updatable = false)
    private Tenant tenant;

    @Column(name = "topup_order_id", nullable = false, length = 36)
    private String topupOrderId;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "topup_order_id", insertable = false, updatable = false)
    private AiCreditTopupOrder topupOrder;

    @Column(name = "billing_period_start", nullable = false)
    private LocalDateTime billingPeriodStart;

    @Column(name = "granted_micro_credits", nullable = false)
    private long grantedMicroCredits;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private TopupGrantStatus status;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void prePersist() {
        if (id == null || id.isBlank()) {
            id = UUID.randomUUID().toString();
        }
        if (status == null) {
            status = TopupGrantStatus.ACTIVE;
        }
        if (createdAt == null) {
            createdAt = LocalDateTime.now(ZoneOffset.UTC);
        }
    }
}

