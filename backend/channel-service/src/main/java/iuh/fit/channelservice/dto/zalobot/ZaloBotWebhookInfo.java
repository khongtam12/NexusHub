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
public class ZaloBotWebhookInfo {

    private String url;

    @JsonProperty("updated_at")
    private Long updatedAt;

    private ZaloBotWebhookVerification verification;
}
