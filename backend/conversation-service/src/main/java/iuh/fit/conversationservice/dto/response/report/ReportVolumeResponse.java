package iuh.fit.conversationservice.dto.response.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
@AllArgsConstructor
public class ReportVolumeResponse {
    private String timezone;
    private List<ReportVolumeDay> days;
}
