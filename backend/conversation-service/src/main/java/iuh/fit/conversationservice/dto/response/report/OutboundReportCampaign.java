package iuh.fit.conversationservice.dto.response.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.time.Instant;

@Getter
@Builder
@AllArgsConstructor
public class OutboundReportCampaign {
    private String id;
    private String name;
    private String channel;
    private String status;
    private Instant startedAt;
    private Instant finishedAt;
    private String replyInboxId;
    private String replyInboxName;
    private long recipients;
    private long sent;
    private long dispatched;
    private long failed;
    private long skipped;
    private long pending;
    private long replied;
    private long unsubscribed;
    private Double replyRate;
    private Double unsubscribeRate;
    private Double medianReplySeconds;
}
