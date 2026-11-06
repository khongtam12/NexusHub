package iuh.fit.conversationservice.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Ticket gắn với đúng một hội thoại (hướng A trong docs/tickets-plan.md). Lưu bảng riêng để sau này
 * có thể mở rộng sang ticket nội bộ hoặc liên kết nhiều hội thoại mà không phải chuyển dữ liệu.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "tickets",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_tickets_conversation", columnNames = "conversation_id"),
                @UniqueConstraint(name = "uk_tickets_tenant_number", columnNames = {"tenant_id", "number"})
        },
        indexes = @Index(name = "idx_tickets_tenant_status", columnList = "tenant_id, status"))
public class Ticket {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "conversation_id", nullable = false, length = 36)
    private String conversationId;

    /** Mã ticket tăng dần theo workspace, hiển thị dạng #number. */
    @Column(nullable = false)
    private long number;

    @Column(name = "type_id", nullable = false, length = 36)
    private String typeId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private TicketStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private TicketPriority priority = TicketPriority.NORMAL;

    /** Giá trị trường tuỳ chỉnh theo key của TicketFieldDefinition. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "field_values", columnDefinition = "jsonb")
    @Builder.Default
    private Map<String, Object> fieldValues = new LinkedHashMap<>();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TicketSource source;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;
}
