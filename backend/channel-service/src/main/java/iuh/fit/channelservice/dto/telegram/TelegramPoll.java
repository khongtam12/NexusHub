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
public class TelegramPoll {

    private String id;

    private String question;

    private List<TelegramPollOption> options;

    private String type;

    @JsonProperty("is_anonymous")
    private Boolean isAnonymous;
}
