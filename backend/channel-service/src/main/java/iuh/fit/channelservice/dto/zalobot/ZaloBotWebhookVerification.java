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
public class ZaloBotWebhookVerification {

    private boolean ok;

    private String url;

    private String outcome;

    private String hint;
}
