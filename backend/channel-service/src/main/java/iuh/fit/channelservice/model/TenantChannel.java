package iuh.fit.channelservice.model;

import jakarta.persistence.*;
import lombok.*;
import org.springframework.boot.jackson.autoconfigure.JacksonProperties;
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ToString
@Entity
@Table(name = "tenant_channels")
public class TenantChannel {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel_type", nullable = false)
    private ChannelType channelType;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    @Column(columnDefinition = "jsonb")
    private String config;

    @Column(name = "is_active", nullable = false)
    private boolean isActive;
}
