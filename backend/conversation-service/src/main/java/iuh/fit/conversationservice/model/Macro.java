package iuh.fit.conversationservice.model;

import iuh.fit.conversationservice.dto.common.MacroActionDto;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "macros", indexes = {
        @Index(name = "idx_macros_tenant_visibility", columnList = "tenant_id, visibility"),
        @Index(name = "idx_macros_tenant_owner", columnList = "tenant_id, owner_id")
})
public class Macro {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(nullable = false, length = 100)
    private String name;

    /** Plain text, biến lưu dạng token {{key}} hoặc {{key|fallback}}. */
    @Column(columnDefinition = "TEXT")
    private String body;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MacroVisibility visibility;

    /** Chỉ có giá trị với macro PERSONAL. */
    @Column(name = "owner_id")
    private String ownerId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "actions", columnDefinition = "jsonb")
    @Builder.Default
    private List<MacroActionDto> actions = new ArrayList<>();

    /** Phạm vi team inbox của macro SHARED. Rỗng nghĩa là dùng được ở mọi inbox. */
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "macro_team_inboxes", joinColumns = @JoinColumn(name = "macro_id"),
            inverseJoinColumns = @JoinColumn(name = "inbox_id", nullable = false),
            inverseForeignKey = @ForeignKey(name = "fk_macro_team_inboxes_inbox"))
    @Builder.Default
    private Set<TeamInbox> inboxes = new LinkedHashSet<>();

    public Set<String> getInboxIds() {
        return inboxes.stream().map(TeamInbox::getId)
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
    }

    @Column(name = "usage_count", nullable = false)
    @Builder.Default
    private long usageCount = 0;

    @Column(name = "last_used_at")
    private LocalDateTime lastUsedAt;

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
