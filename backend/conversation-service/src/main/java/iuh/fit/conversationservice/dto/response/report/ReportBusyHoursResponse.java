package iuh.fit.conversationservice.dto.response.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
@AllArgsConstructor
public class ReportBusyHoursResponse {
    private String timezone;
    private long[][] newConversationsByWeekdayAndHour;
}
