package iuh.fit.workspaceservice.model.billing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "ai_credit_topup_pricing")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AiCreditTopupPricing {

    public static final String DEFAULT_ID = "DEFAULT";

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "unit_price_per_1k_vnd", nullable = false)
    private long unitPricePer1kVnd;

    @Column(name = "min_credits", nullable = false)
    private long minCredits;

    @Column(name = "max_credits", nullable = false)
    private long maxCredits;

    @Column(name = "step_credits", nullable = false)
    private long stepCredits;

    @Builder.Default
    @Column(nullable = false, length = 10)
    private String currency = "VND";

    @Column(name = "updated_by_user_id", length = 100)
    private String updatedByUserId;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void prePersist() {
        if (id == null || id.isBlank()) {
            id = DEFAULT_ID;
        }
        if (currency == null || currency.isBlank()) {
            currency = "VND";
        }
        if (updatedAt == null) {
            updatedAt = LocalDateTime.now(ZoneOffset.UTC);
        }
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = LocalDateTime.now(ZoneOffset.UTC);
    }
}

