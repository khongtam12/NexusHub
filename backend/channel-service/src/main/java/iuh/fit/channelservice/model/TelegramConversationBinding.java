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
@Table(name = "telegram_conversation_bindings")
public class TelegramConversationBinding {

    public static final String CHANNEL_FK = "fk_tg_conversation_bindings_channel";

    @Id
    @Column(name = "conversation_id", nullable = false, updatable = false)
    private String conversationId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "channel_id", nullable = false, foreignKey = @ForeignKey(name = CHANNEL_FK))
    @OnDelete(action = OnDeleteAction.CASCADE)
    private TenantChannel channel;

    @Column(name = "chat_id", nullable = false, length = 64)
    private String chatId;

    @Column(name = "telegram_user_id", length = 64)
    private String telegramUserId;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
