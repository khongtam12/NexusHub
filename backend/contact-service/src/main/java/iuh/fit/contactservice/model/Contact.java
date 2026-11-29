package iuh.fit.contactservice.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import org.hibernate.type.SqlTypes;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "contacts", indexes = {
        @Index(name = "idx_contact_tenant_email", columnList = "tenant_id, email"),
        @Index(name = "idx_contact_tenant_phone", columnList = "tenant_id, phone"),
        @Index(name = "idx_contact_tenant_created", columnList = "tenant_id, createdAt")
})
public class Contact {
    @Id

    @GeneratedValue(strategy = GenerationType.UUID)

    private String id;

    @Column(name = "tenant_id", nullable = false)

    private String tenantId;

    private String name;

    private String email;

    private String phone;

    @Column(columnDefinition = "TEXT")
    private String avatarUrl;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private Company company;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ContactType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ContactStatus status;

    @JsonIgnoreProperties("contact")
    @OneToMany(mappedBy = "contact", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<ContactChannel> channels = new ArrayList<>();

    @JsonIgnoreProperties("contact")
    @OneToMany(mappedBy = "contact", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<ContactNote> notes = new ArrayList<>();

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime lastActivityAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "custom_attributes", columnDefinition = "jsonb")
    @Builder.Default
    private Map<String, Object> customAttributes = new HashMap<>();

    @Column(name = "email_subscribed")
    @Builder.Default
    private Boolean emailSubscribed = true;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
        if (this.type == null) this.type = ContactType.GUEST;
        if (this.status == null) this.status = ContactStatus.ACTIVE;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
