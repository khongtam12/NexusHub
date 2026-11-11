package iuh.fit.channelservice.dto.telegram;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class TelegramMessage {

    @JsonProperty("message_id")
    private Long messageId;

    /** Telegram server timestamp in Unix seconds. */
    private Long date;

    private TelegramUser from;

    private TelegramChat chat;

    private String text;

    /** Chú thích đi kèm ảnh/video, dùng làm nội dung thay thế nếu có. */
    private String caption;

    @JsonProperty("reply_to_message")
    private TelegramMessage replyToMessage;

    @JsonProperty("media_group_id")
    private String mediaGroupId;

    private List<TelegramPhotoSize> photo;

    private TelegramFile document;

    private TelegramFile video;

    @JsonProperty("video_note")
    private TelegramFile videoNote;

    private TelegramFile animation;

    private TelegramFile voice;

    private TelegramFile audio;

    private TelegramSticker sticker;

    private TelegramLocation location;

    private TelegramVenue venue;

    private TelegramContact contact;

    private TelegramPoll poll;

    private TelegramDice dice;
}
