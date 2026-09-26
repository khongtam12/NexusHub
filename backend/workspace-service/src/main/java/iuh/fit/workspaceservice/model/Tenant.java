package iuh.fit.workspaceservice.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(
        name = "tenant",
        uniqueConstraints = {
                @UniqueConstraint(columnNames = "slug")
        }
)
public class Tenant {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @Column(nullable = false)
    private String name;

    @Column(name = "customer_facing_name")
    private String customerFacingName;

    @Builder.Default
    @Column(name = "timezone", columnDefinition = "varchar(255) default 'Asia/Ho_Chi_Minh'")
    private String timezone = "Asia/Ho_Chi_Minh";

    @Column(nullable = false, unique = true)
    private String slug;

    @Column(name = "app_id", unique = true, length = 20)
    private String appId;

    // @Enumerated(STRING), không phải AttributeConverter: đã thử converter và xác nhận bằng
    // thực nghiệm trên Postgres thật rằng trên Hibernate 7 (Boot 4.1) nó KHÔNG mang lại khác
    // biệt gì so với @Enumerated — Hibernate vẫn sinh CHECK constraint y hệt trong cả hai
    // trường hợp. Giữ @Enumerated cho đơn giản, không thêm lớp converter cho một thứ không có
    // tác dụng.
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TenantStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TenantMode activeMode;
    @Column(nullable = false)
    private Integer maxAgents;

    @Column(nullable = false)
    private Integer maxChannels;

    @Column(nullable = false)
    private Integer maxKbSizeMb;

    @Builder.Default
    @Column(name = "enable_companies", columnDefinition = "boolean default true")
    private boolean enableCompanies = true;
    @Builder.Default
    @Column(name = "prevent_company_updates", columnDefinition = "boolean default false")
    private boolean preventCompanyUpdates = false;
    @Builder.Default
    @Column(name = "enable_test_workspace", columnDefinition = "boolean default false")
    private boolean enableTestWorkspace = false;
    @Builder.Default
    @Column(name = "show_attribution", columnDefinition = "boolean default true")
    private boolean showAttribution = true;
    @Builder.Default
    @Column(name = "disable_team_mentions", columnDefinition = "boolean default false")
    private boolean disableTeamMentions = false;
    @Builder.Default
    @Column(name = "hide_csat_scores", columnDefinition = "boolean default false")
    private boolean hideCsatScores = false;
    @Builder.Default
    @Column(name = "deleted", columnDefinition = "boolean default false")
    private boolean deleted = false;
    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;
    @Builder.Default
    @Column(name = "show_teammate_presence", columnDefinition = "boolean default true")
    private Boolean showTeammatePresence = true;
    @Builder.Default
    @Column(name = "auto_away_enabled", columnDefinition = "boolean default true")
    private Boolean autoAwayEnabled = true;
    @Builder.Default
    @Column(name = "auto_away_inactivity_minutes", columnDefinition = "int default 15")
    private Integer autoAwayInactivityMinutes = 15;

    @OneToMany(
            mappedBy = "tenant",
            cascade = CascadeType.ALL,
            orphanRemoval = true,
            fetch = FetchType.LAZY
    )
    @Builder.Default
    private List<TenantDomain> domains = new ArrayList<>();

    // Nullable: ddl-auto=update thêm cột vào bảng đã có dữ liệu, các bản ghi cũ để trống —
    // cùng cách xử lý User.createdAt ở identity-service (P0 Phase 4).
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now(ZoneOffset.UTC);
    }
}