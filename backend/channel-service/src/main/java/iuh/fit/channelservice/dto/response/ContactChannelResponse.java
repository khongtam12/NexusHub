package iuh.fit.channelservice.dto.response;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.*;

/** Liên kết giữa một contact và định danh của họ trên một kênh cụ thể. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ContactChannelResponse {
    private String id;
    private String channelType;
    private String externalUserId;
}
