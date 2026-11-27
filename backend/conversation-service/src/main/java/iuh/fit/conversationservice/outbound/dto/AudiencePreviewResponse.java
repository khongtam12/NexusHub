package iuh.fit.conversationservice.outbound.dto;

import iuh.fit.conversationservice.outbound.model.RecipientSkipReason;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AudiencePreviewResponse {
    private long total;
    private long eligible;
    private Map<RecipientSkipReason, Long> skipped;
}
