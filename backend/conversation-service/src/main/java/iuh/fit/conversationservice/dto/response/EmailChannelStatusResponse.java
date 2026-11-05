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
public class EmailChannelStatusResponse {
    private String channelId;
    private String tenantId;
    private String mailboxEmail;
    private String targetInboxId;
    private String status;
    private Boolean canSend;
    private String reason;
    private String brandId;
}
