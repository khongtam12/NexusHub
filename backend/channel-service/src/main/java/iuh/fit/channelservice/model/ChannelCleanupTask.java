package iuh.fit.channelservice.model;

import iuh.fit.channelservice.util.EncryptedStringConverter;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/**
 * Việc dọn dẹp phía nền tảng ngoài còn nợ sau khi đổi hoặc xoá kênh (Telegram: gỡ
 * webhook của bot cũ). Không gắn khoá ngoại với kênh vì phải sống qua cả lúc kênh bị
 * xoá cứng.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ToString
@Entity
@Table(name = "channel_cleanup_tasks")
public class ChannelCleanupTask {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false, length = 36)
    private String id;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel_type", nullable = false, length = 32)
    private ChannelType channelType;

    @Column(name = "previous_channel_id", nullable = false)
    private String previousChannelId;

    /** Thông tin xác thực để còn gọi được nền tảng ngoài (Telegram: bot token). */
    @ToString.Exclude
    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "credential", nullable = false, length = 1000)
    private String credential;

    /** Tên dễ đọc cho log (Telegram: bot username). */
    @Column(name = "label")
    private String label;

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
