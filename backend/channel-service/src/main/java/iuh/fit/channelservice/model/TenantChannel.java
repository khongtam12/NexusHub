package iuh.fit.channelservice.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.*;
import org.springframework.boot.jackson.autoconfigure.JacksonProperties;
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ToString(exclude = "refreshTokens")
@Entity
@Table(name = "tenant_channels")
public class TenantChannel {
    @Id
    private String id;
    private ChannelType channelType;
    private String displayName;
    @Column(columnDefinition = "jsonb")
    private String config;
    private boolean isActive;
}
