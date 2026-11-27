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
@Table(name = "payment_transaction", uniqueConstraints = {
        @UniqueConstraint(name = "uk_payment_order_attempt", columnNames = {"billing_order_id", "attempt_number"}),
        @UniqueConstraint(name = "uk_payment_provider_transaction", columnNames = {"provider", "provider_transaction_id"})
}, indexes = @Index(name = "idx_payment_transaction_order", columnList = "billing_order_id,created_at"))
public class PaymentTransaction {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "billing_order_id", nullable = false, updatable = false)
    private BillingOrder billingOrder;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private PaymentProviderType provider;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private PaymentTransactionStatus status;

    @Column(name = "attempt_number", nullable = false)
    private Integer attemptNumber;

    @Column(name = "provider_checkout_id", length = 160)
    private String providerCheckoutId;

    @Column(name = "provider_transaction_id", length = 160)
    private String providerTransactionId;

    @Column(name = "amount_minor", nullable = false)
    private Long amountMinor;

    @Column(nullable = false, length = 3)
    private String currency;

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

    @Column(name = "failure_code", length = 100)
    private String failureCode;

    @Column(name = "failure_message", length = 1000)
    private String failureMessage;

    @Column(name = "succeeded_at")
    private LocalDateTime succeededAt;

    @Column(name = "failed_at")
    private LocalDateTime failedAt;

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
