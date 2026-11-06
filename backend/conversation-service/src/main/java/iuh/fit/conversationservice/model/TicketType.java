package iuh.fit.conversationservice.model;

import iuh.fit.conversationservice.dto.common.TicketFieldDefinition;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Loại ticket (ví dụ "Hoàn tiền", "Báo lỗi") kèm các trường tuỳ chỉnh. Quản lý ở Settings › Tickets. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "ticket_types", indexes = @Index(name = "idx_ticket_types_tenant", columnList = "tenant_id"))
public class TicketType {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(nullable = false, length = 100)
    private String name;

    /** Emoji hiển thị cạnh tên. */
    @Column(length = 16)
    private String icon;

    @Column(length = 500)
    private String description;

    /** Loại bị tắt không chọn được khi tạo ticket mới; ticket cũ vẫn giữ. */
    @Column(nullable = false)
    @Builder.Default
    private boolean active = true;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "fields", columnDefinition = "jsonb")
    @Builder.Default
    private List<TicketFieldDefinition> fields = new ArrayList<>();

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
