package iuh.fit.conversationservice.dto.response.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.util.Map;

@Getter
@Builder
@AllArgsConstructor
public class ReportAutomationResponse {
    private long newConversations;
    private long handedOff;
    private long botResolved;
    private Double handoffRate;
    private Double botResolutionRate;
    private Map<String, Long> handoffReasons;
}
