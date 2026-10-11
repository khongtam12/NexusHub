package iuh.fit.channelservice.dto.telegram;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class TelegramMessage {

    @JsonProperty("message_id")
    private Long messageId;

    private TelegramUser from;

    private TelegramChat chat;

    /** Null với ảnh/sticker/voice - các loại chưa hỗ trợ ở giai đoạn này. */
    private String text;

    /** Chú thích đi kèm ảnh/video, dùng làm nội dung thay thế nếu có. */
    private String caption;

    @JsonProperty("reply_to_message")
    private TelegramMessage replyToMessage;
}
