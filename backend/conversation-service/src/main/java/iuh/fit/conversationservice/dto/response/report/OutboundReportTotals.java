package iuh.fit.conversationservice.dto.response.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
@AllArgsConstructor
public class OutboundReportTotals {
    private long campaigns;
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
