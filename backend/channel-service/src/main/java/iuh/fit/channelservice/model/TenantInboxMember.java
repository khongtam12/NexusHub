package iuh.fit.channelservice.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ToString
@Entity
@Table(
        name = "tenant_inbox_members",
        uniqueConstraints = {
                @UniqueConstraint(columnNames = {"inbox_id", "member_id"})
        }
)
public class TenantInboxMember {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "inbox_id", nullable = false)
    private String inboxId;

    @Column(name = "member_id", nullable = false)
    private String memberId; // TenantMember id from membership-service

    @Column(name = "role_in_inbox")
    private String roleInInbox; // e.g. AGENT, MANAGER

    @Column(name = "is_primary", nullable = false)
    private boolean isPrimary;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
