package iuh.fit.channelservice.dto.telegram;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class TelegramVenue {

    private TelegramLocation location;

    private String title;

    private String address;
}
