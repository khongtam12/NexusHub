package iuh.fit.channelservice.dto.zalobot;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ZaloBotUser {

    private String id;

    @JsonProperty("display_name")
    private String displayName;

    @JsonProperty("is_bot")
    private Boolean isBot;
}
