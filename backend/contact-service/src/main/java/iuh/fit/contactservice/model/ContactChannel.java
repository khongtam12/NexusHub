package iuh.fit.contactservice.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "contact_channels")
public class ContactChannel {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ChannelType channelType;

    @Column(nullable = false)
    private String externalUserId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "contact_id")
    private Contact contact;

    @JsonIgnore
    @Column(name = "tenant_id")
    private String tenantId;

    @PrePersist
    @PreUpdate
    void syncTenantFromContact() {
        if (contact != null) {
            tenantId = contact.getTenantId();
        }
    }
}
