package iuh.fit.channelservice.dto.facebook;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.*;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class FacebookEntry {
    private String id;
    private Long time;
    private List<FacebookMessaging> messaging;
}
