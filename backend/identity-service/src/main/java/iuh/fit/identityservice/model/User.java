package iuh.fit.identityservice.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import iuh.fit.identityservice.model.converter.SystemRoleConverter;
import iuh.fit.identityservice.model.converter.UserStatusConverter;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.model.enums.UserStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ToString(exclude = "refreshTokens")
@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @Column(nullable = false, unique = true, length = 255)
    private String email;

    @Column(nullable = false, length = 255)
    private String password;

    @Column(unique = true, length = 255)
    private String googleId;

    @Column(unique = true, length = 255)
    private String githubId;

    @Column(length = 120)
    private String firstName;

    @Column(length = 120)
    private String lastName;

    @Column(name = "avatar_url", length = 500)
    private String avatarUrl;

    // Dùng converter thay cho @Enumerated để không bị gắn CHECK constraint — xem
    // AdminAuditActionConverter để biết đầy đủ lý do.
    @Convert(converter = UserStatusConverter.class)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private UserStatus status = UserStatus.ACTIVE;

    @Convert(converter = SystemRoleConverter.class)
    @Column(nullable = false, length = 30)
    @Builder.Default
    private SystemRole systemRole = SystemRole.USER;

    @Column(name = "last_active_tenant_id", length = 36)
    private String lastActiveTenantId;

    // Nullable: ddl-auto=update thêm cột vào bảng đã có dữ liệu, các bản ghi cũ để trống.
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @JsonIgnore
    @Builder.Default
    @OneToMany(mappedBy = "user")
    private List<UserRefreshToken> refreshTokens = new ArrayList<>();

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
