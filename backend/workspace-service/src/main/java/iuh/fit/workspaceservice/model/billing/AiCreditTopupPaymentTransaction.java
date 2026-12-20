package iuh.fit.workspaceservice.model.billing;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(
        name = "ai_credit_topup_payment_transaction",
        indexes = {
                @Index(name = "idx_topup_payment_tx_order", columnList = "topup_order_id, received_at"),
                @Index(name = "idx_topup_payment_tx_provider_tx", columnList = "provider, provider_transaction_id")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AiCreditTopupPaymentTransaction {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "topup_order_id", nullable = false, length = 36)
    private String topupOrderId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "topup_order_id", insertable = false, updatable = false)
    private AiCreditTopupOrder topupOrder;

    @Column(name = "tenant_id", nullable = false, length = 36)
    private String tenantId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private PaymentProviderType provider;

    @Column(name = "provider_transaction_id", length = 160)
    private String providerTransactionId;

    @Column(name = "provider_event_id", length = 160)
    private String providerEventId;

    @Column(name = "amount_vnd", nullable = false)
    private long amountVnd;

    @Builder.Default
    @Column(nullable = false, length = 10)
    private String currency = "VND";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private TopupPaymentTransactionStatus status;

    @Column(name = "raw_payload", columnDefinition = "TEXT")
    private String rawPayload;

    @Column(name = "received_at", nullable = false)
    private LocalDateTime receivedAt;

    @PrePersist
    void prePersist() {
        if (id == null || id.isBlank()) {
            id = UUID.randomUUID().toString();
        }
        if (currency == null || currency.isBlank()) {
            currency = "VND";
        }
        if (receivedAt == null) {
            receivedAt = LocalDateTime.now(ZoneOffset.UTC);
        }
    }
}

