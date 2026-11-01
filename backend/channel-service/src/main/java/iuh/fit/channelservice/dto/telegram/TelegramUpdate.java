package iuh.fit.channelservice.dto.telegram;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

/**
 * Một "update" do Telegram đẩy về webhook. Telegram gửi rất nhiều loại update
 * (edited_message, callback_query, my_chat_member...), ta chỉ đọc phần cần dùng
 * và bỏ qua phần còn lại.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class TelegramUpdate {

    @JsonProperty("update_id")
    private Long updateId;

    private TelegramMessage message;

    @JsonProperty("message_reaction")
    private TelegramMessageReactionUpdated messageReaction;
}
