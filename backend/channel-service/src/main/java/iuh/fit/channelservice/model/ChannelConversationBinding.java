package iuh.fit.channelservice.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;

/** Hội thoại được trả lời về đâu phía nền tảng ngoài. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "channel_conversation_bindings")
public class ChannelConversationBinding {

    public static final String CHANNEL_FK = "fk_channel_conversation_bindings_channel";

    @Id
    @Column(name = "conversation_id", nullable = false, updatable = false)
    private String conversationId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "channel_id", nullable = false, foreignKey = @ForeignKey(name = CHANNEL_FK))
    @OnDelete(action = OnDeleteAction.CASCADE)
    private TenantChannel channel;

    /** Telegram: chat_id. */
    @Column(name = "external_chat_id", nullable = false, length = 128)
    private String externalChatId;

    /** Telegram: user id của khách. */
    @Column(name = "external_user_id", length = 128)
    private String externalUserId;

    /** Dữ liệu riêng của từng kênh, ví dụ mốc được phép trả lời. Telegram chưa dùng. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metadata", columnDefinition = "jsonb")
    private Map<String, Object> metadata;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
