package iuh.fit.conversationservice.dto.response.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
@AllArgsConstructor
public class ReportDurationStat {
    private Double medianSeconds;
    private Double p90Seconds;
    private long sampleSize;
}
