package iuh.fit.conversationservice.dto.response.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
@AllArgsConstructor
public class ReportResponseTimesResponse {
    private ReportDurationStat waitForAssignment;
    private ReportDurationStat firstResponse;
    private ReportDurationStat resolution;
    private long resolvedConversations;
    private long reopenedConversations;
    private Double reopenRate;
}
