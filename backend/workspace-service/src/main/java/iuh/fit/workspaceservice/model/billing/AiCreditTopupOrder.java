package iuh.fit.workspaceservice.model.billing;

import iuh.fit.workspaceservice.model.Tenant;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(name = "ai_credit_topup_order", uniqueConstraints = {
        @UniqueConstraint(name = "uk_topup_order_number", columnNames = "order_number"),
        @UniqueConstraint(name = "uk_topup_order_id_tenant", columnNames = { "id", "tenant_id" }),
        @UniqueConstraint(name = "uk_topup_order_tenant_idempotency", columnNames = { "tenant_id", "idempotency_key" })
}, indexes = {
        @Index(name = "idx_topup_order_tenant_created", columnList = "tenant_id, created_at"),
        @Index(name = "idx_topup_order_status_expires", columnList = "status, payment_expires_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AiCreditTopupOrder {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "order_number", nullable = false, length = 64)
    private String orderNumber;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", insertable = false, updatable = false)
    private Tenant tenant;

    @Column(name = "credits_amount", nullable = false)
    private long creditsAmount;

    @Column(name = "unit_price_per_1k_vnd_snapshot", nullable = false)
    private long unitPricePer1kVndSnapshot;

    @Column(name = "amount_vnd", nullable = false)
    private long amountVnd;

    @Builder.Default
    @Column(nullable = false, length = 10)
    private String currency = "VND";

    @Column(name = "billing_period_start", nullable = false)
    private LocalDateTime billingPeriodStart;

    @Column(name = "grant_expires_at_snapshot", nullable = false)
    private LocalDateTime grantExpiresAtSnapshot;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private TopupOrderStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_provider", nullable = false, length = 32)
    private PaymentProviderType paymentProvider;

    @Column(name = "provider_payment_ref", length = 160)
    private String providerPaymentRef;

    @Column(name = "checkout_url", length = 1000)
    private String checkoutUrl;

    @Column(name = "qr_url", length = 1000)
    private String qrUrl;

    @Column(name = "payment_content", length = 160)
    private String paymentContent;

    @Column(name = "bank_public_id", length = 160)
    private String bankPublicId;

    @Builder.Default
    @Column(name = "provider_sandbox", nullable = false)
    private boolean providerSandbox = false;

    @Column(name = "payment_expires_at", nullable = false)
    private LocalDateTime paymentExpiresAt;

    @Column(name = "idempotency_key", nullable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "requested_by_user_id", nullable = false, length = 64)
    private String requestedByUserId;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Column(name = "canceled_at")
    private LocalDateTime canceledAt;

    @Column(name = "review_reason", length = 500)
    private String reviewReason;

    @Version
    @Builder.Default
    @Column(name = "entity_version", nullable = false)
    private Long entityVersion = 0L;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void prePersist() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (id == null || id.isBlank()) {
            id = UUID.randomUUID().toString();
        }
        if (currency == null || currency.isBlank()) {
            currency = "VND";
        }
        if (createdAt == null) {
            createdAt = now;
        }
        if (updatedAt == null) {
            updatedAt = now;
        }
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = LocalDateTime.now(ZoneOffset.UTC);
    }
}
