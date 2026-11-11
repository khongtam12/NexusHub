package iuh.fit.conversationservice.dto.response.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Getter
@Builder
@AllArgsConstructor
public class OutboundReportResponse {
    private LocalDate from;
    private LocalDate to;
    private String timezone;
    private OutboundReportTotals summary;
    private Map<String, OutboundReportTotals> byChannel;
    private Map<String, Long> skipReasons;
    private List<OutboundReportCampaign> campaigns;
    private boolean truncated;
}
