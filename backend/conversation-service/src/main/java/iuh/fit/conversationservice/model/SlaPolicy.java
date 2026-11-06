package iuh.fit.conversationservice.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Cam kết thời gian phản hồi/xử lý. Gắn cho team inbox, hoặc là policy mặc định của workspace
 * (áp dụng cho inbox không có policy riêng; policy mặc định không gắn inbox nào).
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "sla_policies", indexes = @Index(name = "idx_sla_policies_tenant", columnList = "tenant_id"))
public class SlaPolicy {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "is_default", nullable = false)
    private boolean defaultPolicy;

    /** null nghĩa là không áp dụng mục tiêu này. */
    @Column(name = "first_response_minutes")
    private Integer firstResponseMinutes;

    @Column(name = "next_response_minutes")
    private Integer nextResponseMinutes;

    @Column(name = "resolution_minutes")
    private Integer resolutionMinutes;

    @Column(name = "business_hours_only", nullable = false)
    private boolean businessHoursOnly;

    @Column(nullable = false)
    @Builder.Default
    private boolean active = true;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "sla_policy_team_inboxes", joinColumns = @JoinColumn(name = "policy_id"))
    @Column(name = "inbox_id", nullable = false, length = 36)
    @Builder.Default
    private Set<String> inboxIds = new LinkedHashSet<>();

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "updated_by")
    private String updatedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
