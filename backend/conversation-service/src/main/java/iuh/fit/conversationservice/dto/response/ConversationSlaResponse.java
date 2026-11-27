package iuh.fit.conversationservice.dto.response;

import iuh.fit.conversationservice.model.SlaMetric;
import iuh.fit.conversationservice.model.SlaTargetStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

/** SLA của một hội thoại: policy đã gắn (snapshot) và các mục tiêu. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConversationSlaResponse {
    private String conversationId;
    private String policyId;
    private String policyName;
    private boolean removed;
    private Instant attachedAt;
    private Instant removedAt;
    private List<Target> targets;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Target {
        private String id;
        private SlaMetric metric;
        private SlaTargetStatus status;
        private int targetMinutes;
        private boolean businessHoursOnly;
        private Instant startedAt;
        private Instant warnAt;
        private Instant dueAt;
        private Instant completedAt;
    }
}
