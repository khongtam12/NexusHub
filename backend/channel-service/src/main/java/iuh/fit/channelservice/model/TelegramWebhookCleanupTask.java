package iuh.fit.channelservice.model;

import iuh.fit.channelservice.util.EncryptedStringConverter;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ToString
@Entity
@Table(name = "telegram_webhook_cleanup_tasks")
public class TelegramWebhookCleanupTask {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @Column(name = "channel_id", nullable = false)
    private String previousChannelId;

    @ToString.Exclude
    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "bot_token", nullable = false, length = 1000)
    private String botToken;

    @Column(name = "bot_username")
    private String botUsername;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(nullable = false)
    private boolean resolved;

    @Column(name = "resolved_at")
    private Instant resolvedAt;
}
