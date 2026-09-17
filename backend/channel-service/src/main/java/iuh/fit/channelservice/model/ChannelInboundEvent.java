package iuh.fit.channelservice.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;

/**
 * Dấu vết chống xử lý trùng một sự kiện đến từ kênh ngoài (Telegram: update_id).
 * Nền tảng ngoài gửi lại khi không nhận được phản hồi thành công, nên một sự kiện có
 * thể tới nhiều lần.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "channel_inbound_events")
public class ChannelInboundEvent {

    public static final String CHANNEL_FK = "fk_channel_inbound_events_channel";

    @Id
    @Column(name = "id", nullable = false, updatable = false, length = 200)
    private String id;

    public static String idOf(String channelId, String externalEventId) {
        return channelId + ":" + externalEventId;
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "channel_id", nullable = false, foreignKey = @ForeignKey(name = CHANNEL_FK))
    @OnDelete(action = OnDeleteAction.CASCADE)
    private TenantChannel channel;

    @Column(name = "external_event_id", nullable = false, length = 128)
    private String externalEventId;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt;
}
