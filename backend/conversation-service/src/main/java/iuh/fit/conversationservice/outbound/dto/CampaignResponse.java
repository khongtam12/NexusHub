package iuh.fit.conversationservice.outbound.dto;

import iuh.fit.conversationservice.outbound.model.CampaignChannel;
import iuh.fit.conversationservice.outbound.model.CampaignStatus;
import iuh.fit.conversationservice.outbound.model.RecipientStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CampaignResponse {
    private String id;
    private String name;
    private CampaignChannel channel;
    private String channelId;
    private String segmentId;
    private String replyInboxId;
    private String replyInboxName;
    private String subject;
    private String body;
    private CampaignStatus status;
    private Instant scheduledAt;
    private Instant startedAt;
    private Instant finishedAt;
    private String failureReason;
    private String createdBy;
    private Instant createdAt;
    private Instant updatedAt;
    private Map<RecipientStatus, Long> recipientCounts;
    private long repliedCount;
}
