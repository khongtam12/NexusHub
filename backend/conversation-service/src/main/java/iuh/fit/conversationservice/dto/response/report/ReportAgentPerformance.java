package iuh.fit.conversationservice.dto.response.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder(toBuilder = true)
@AllArgsConstructor
public class ReportAgentPerformance {
    private String agentId;
    private String name;
    private String email;
    private String avatarUrl;
    private long assigned;
    private long resolved;
    private long transferredAway;
    private Double medianFirstResponseSeconds;
    private long firstResponseSampleSize;
}
