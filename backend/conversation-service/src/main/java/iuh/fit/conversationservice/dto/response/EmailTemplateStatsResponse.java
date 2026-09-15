package iuh.fit.conversationservice.dto.response;

import iuh.fit.conversationservice.model.EmailTemplateType;
import lombok.Builder;
import lombok.Data;

import java.util.Map;

@Data
@Builder
public class EmailTemplateStatsResponse {
    private long total;
    private long active;
    private long inactive;
    private Map<EmailTemplateType, Long> byType;
}
