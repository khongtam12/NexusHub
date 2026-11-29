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
public class ZaloBotUpdate {

    @JsonProperty("event_name")
    private String eventName;

    private ZaloBotMessage message;
}
