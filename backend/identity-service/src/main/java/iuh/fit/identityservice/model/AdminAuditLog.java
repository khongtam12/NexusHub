package iuh.fit.identityservice.model;

import iuh.fit.identityservice.model.enums.AdminAuditAction;
import iuh.fit.identityservice.model.enums.AdminAuditOutcome;
import iuh.fit.identityservice.model.converter.AdminAuditActionConverter;
import iuh.fit.identityservice.model.converter.AdminAuditOutcomeConverter;
import iuh.fit.identityservice.model.converter.SystemRoleConverter;
import iuh.fit.identityservice.model.enums.SystemRole;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(
        name = "admin_audit_logs",
        indexes = {
                @Index(name = "idx_admin_audit_created_at", columnList = "created_at"),
                @Index(name = "idx_admin_audit_actor", columnList = "actor_user_id"),
                @Index(name = "idx_admin_audit_action", columnList = "action")
        }
)
public class AdminAuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @Column(name = "actor_user_id", length = 36)
    private String actorUserId;

    @Column(name = "actor_email", length = 255)
    private String actorEmail;

    // Cùng enum SystemRole với User.systemRole — dùng chung converter, xem
    // SystemRoleConverter để biết vì sao không dùng @Enumerated.
    @Convert(converter = SystemRoleConverter.class)
    @Column(name = "actor_role", length = 30)
    private SystemRole actorRole;

    // Dùng converter thay cho @Enumerated để cột này không bị gắn CHECK constraint —
    // xem AdminAuditActionConverter để biết vì sao.
    @Convert(converter = AdminAuditActionConverter.class)
    @Column(nullable = false, length = 40)
    private AdminAuditAction action;

    @Column(name = "target_type", length = 40)
    private String targetType;

    @Column(name = "target_id", length = 255)
    private String targetId;

    @Column(name = "value_before", length = 500)
    private String valueBefore;

    @Column(name = "value_after", length = 500)
    private String valueAfter;

    @Column(length = 500)
    private String reason;

    @Convert(converter = AdminAuditOutcomeConverter.class)
    @Column(nullable = false, length = 20)
    private AdminAuditOutcome outcome;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "user_agent", length = 255)
    private String userAgent;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
