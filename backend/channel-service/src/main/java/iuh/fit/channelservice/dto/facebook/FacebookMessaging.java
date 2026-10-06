package iuh.fit.channelservice.dto.facebook;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class FacebookMessaging {
    private FacebookParty sender;
    private FacebookParty recipient;
    private Long timestamp;
    private FacebookMessage message;
    private FacebookPostback postback;
    private FacebookReaction reaction;
}
