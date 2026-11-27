package iuh.fit.conversationservice.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/**
 * SLA đã gắn cho một hội thoại: bản chụp mục tiêu của policy lúc gắn, để sửa/xoá policy
 * sau đó không làm đổi hạn của hội thoại. Mỗi hội thoại có tối đa một bản ghi.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "conversation_slas")
public class ConversationSla {

    @Id
    @Column(name = "conversation_id", nullable = false, updatable = false, length = 36)
    private String conversationId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id", foreignKey = @ForeignKey(name = "fk_sla_conversation"))
    private Conversation conversation;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "policy_id", length = 36)
    private String policyId;

    @Column(name = "policy_name", length = 100)
    private String policyName;

    @Column(name = "first_response_minutes")
    private Integer firstResponseMinutes;

    @Column(name = "next_response_minutes")
    private Integer nextResponseMinutes;

    @Column(name = "resolution_minutes")
    private Integer resolutionMinutes;

    @Column(name = "business_hours_only", nullable = false)
    private boolean businessHoursOnly;

    @Column(name = "attached_at", nullable = false)
    private Instant attachedAt;

    /** Đã bị gỡ bởi người có quyền inbox:remove_sla; không tạo thêm mục tiêu mới. */
    @Column(nullable = false)
    private boolean removed;

    @Column(name = "removed_at")
    private Instant removedAt;

    @Column(name = "removed_by")
    private String removedBy;
}
