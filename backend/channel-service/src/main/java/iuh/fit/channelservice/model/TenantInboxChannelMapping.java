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
        name = "tenant_inbox_channel_mappings",
        uniqueConstraints = {
                @UniqueConstraint(columnNames = {"inbox_id", "channel_id"})
        }
)
public class TenantInboxChannelMapping {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Column(name = "inbox_id", nullable = false)
    private String inboxId;

    @Column(name = "channel_id", nullable = false)
    private String channelId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
