package iuh.fit.conversationservice.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChannelStatusResponse {
    private String channelId;
    private String tenantId;
    private String channelType;
    private String status;
    private Boolean canSend;
    private String reason;
    private String brandId;
}
