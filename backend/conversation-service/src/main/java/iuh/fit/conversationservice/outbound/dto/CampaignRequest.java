package iuh.fit.conversationservice.outbound.dto;

import iuh.fit.conversationservice.outbound.model.CampaignChannel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CampaignRequest {
    private String name;
    private CampaignChannel channel;
    private String channelId;
    private String segmentId;
    private String replyInboxId;
    private String subject;
    private String body;
}
