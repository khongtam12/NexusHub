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
public class TelegramMessageReactionUpdated {

    private TelegramChat chat;

    @JsonProperty("message_id")
    private Long messageId;

    private TelegramUser user;

    private Long date;

    @JsonProperty("old_reaction")
    private List<TelegramReactionType> oldReaction;

    @JsonProperty("new_reaction")
    private List<TelegramReactionType> newReaction;
}
