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
public class TelegramReactionType {

    public static final String TYPE_EMOJI = "emoji";

    private String type;

    private String emoji;

    @JsonProperty("custom_emoji_id")
    private String customEmojiId;
}
