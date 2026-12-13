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
@Table(name = "channel_outbound_deliveries")
public class ChannelOutboundDelivery {

    public static final String CHANNEL_FK = "fk_channel_outbound_deliveries_channel";

    @Id
    @Column(name = "message_id", nullable = false, updatable = false)
    private String messageId;

    @Column(name = "conversation_id")
    private String conversationId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "channel_id", foreignKey = @ForeignKey(name = CHANNEL_FK))
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private TenantChannel channel;

    /** Người nhận phía nền tảng ngoài (Telegram: chat_id). */
    @Column(name = "recipient_external_id", length = 128)
    private String recipientExternalId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ChannelDeliveryStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "claimed_at")
    private Instant claimedAt;

    @Column(name = "sent_parts", nullable = false, columnDefinition = "integer default 0")
    private int sentParts;

    // Null on legacy rows: their combined cursor cannot be safely split.
    @Column(name = "sent_text_parts")
    private Integer sentTextParts;

    @Column(name = "sent_attachment_parts")
    private Integer sentAttachmentParts;
}
