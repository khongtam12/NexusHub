package iuh.fit.conversationservice.dto.response.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDate;
import java.util.Map;

@Getter
@Builder
@AllArgsConstructor
public class ReportOverviewResponse {
    private LocalDate from;
    private LocalDate to;
    private String timezone;
    private long newConversations;
    private long resolvedConversations;
    private long previousNewConversations;
    private long previousResolvedConversations;
    private Map<String, Long> openByStatus;
}
