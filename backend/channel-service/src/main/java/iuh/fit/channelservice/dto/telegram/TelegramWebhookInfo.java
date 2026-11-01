package iuh.fit.channelservice.dto.telegram;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.util.List;

/**
 * Kết quả getWebhookInfo của Bot API. {@code lastErrorMessage} là thứ đáng giá
 * nhất khi debug: Telegram nói thẳng vì sao nó không gọi được webhook (URL sai,
 * chứng chỉ hỏng, service trả lỗi...).
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class TelegramWebhookInfo {

    /** Rỗng nghĩa là bot chưa gắn webhook nào. */
    private String url;

    @JsonProperty("pending_update_count")
    private Integer pendingUpdateCount;

    /** Unix time (giây) của lần lỗi gần nhất. */
    @JsonProperty("last_error_date")
    private Long lastErrorDate;

    @JsonProperty("last_error_message")
    private String lastErrorMessage;

    @JsonProperty("ip_address")
    private String ipAddress;

    @JsonProperty("max_connections")
    private Integer maxConnections;

    @JsonProperty("allowed_updates")
    private List<String> allowedUpdates;
}
