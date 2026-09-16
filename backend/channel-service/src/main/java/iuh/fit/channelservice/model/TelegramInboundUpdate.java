package iuh.fit.channelservice.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "telegram_inbound_updates")
public class TelegramInboundUpdate {

    public static final String CHANNEL_FK = "fk_tg_inbound_updates_channel";

    @Id
    @Column(name = "id", nullable = false, updatable = false, length = 128)
    private String id;

    public static String idOf(String channelId, Long updateId) {
        return channelId + ":" + updateId;
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "channel_id", nullable = false, foreignKey = @ForeignKey(name = CHANNEL_FK))
    @OnDelete(action = OnDeleteAction.CASCADE)
    private TenantChannel channel;

    @Column(name = "update_id", nullable = false)
    private Long updateId;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt;
}
