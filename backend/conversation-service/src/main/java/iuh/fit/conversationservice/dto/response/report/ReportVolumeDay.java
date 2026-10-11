package iuh.fit.conversationservice.dto.response.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDate;
import java.util.Map;

@Getter
@Builder
@AllArgsConstructor
public class ReportVolumeDay {
    private LocalDate date;
    private long newConversations;
    private long resolvedConversations;
    private Map<String, Long> newByChannel;
    private Map<String, Long> resolvedByChannel;
}
