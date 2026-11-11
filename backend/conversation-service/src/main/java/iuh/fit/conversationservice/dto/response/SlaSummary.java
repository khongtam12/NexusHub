package iuh.fit.conversationservice.dto.response;

import iuh.fit.conversationservice.model.SlaMetric;
import iuh.fit.conversationservice.model.SlaTargetStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Mục tiêu SLA gấp nhất đang mở của một hội thoại (để hiện badge trong danh sách):
 * mục tiêu đã trễ hạn được ưu tiên, sau đó là mục tiêu có hạn sớm nhất.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SlaSummary {
    private SlaMetric metric;
    private SlaTargetStatus status;
    private Instant startedAt;
    private Instant warnAt;
    private Instant dueAt;
}
