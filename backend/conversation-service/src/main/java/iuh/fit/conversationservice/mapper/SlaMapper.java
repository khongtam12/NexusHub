package iuh.fit.conversationservice.mapper;

import iuh.fit.conversationservice.dto.response.ConversationSlaResponse;
import iuh.fit.conversationservice.dto.response.SlaPolicyResponse;
import iuh.fit.conversationservice.model.ConversationSla;
import iuh.fit.conversationservice.model.ConversationSlaTarget;
import iuh.fit.conversationservice.model.SlaPolicy;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class SlaMapper {

    public SlaPolicyResponse toResponse(SlaPolicy policy) {
        return SlaPolicyResponse.builder()
                .id(policy.getId())
                .name(policy.getName())
                .defaultPolicy(policy.isDefaultPolicy())
                .firstResponseMinutes(policy.getFirstResponseMinutes())
                .nextResponseMinutes(policy.getNextResponseMinutes())
                .resolutionMinutes(policy.getResolutionMinutes())
                .businessHoursOnly(policy.isBusinessHoursOnly())
                .active(policy.isActive())
                .inboxIds(policy.getInboxIds() == null ? List.of() : new ArrayList<>(policy.getInboxIds()))
                .createdBy(policy.getCreatedBy())
                .updatedBy(policy.getUpdatedBy())
                .createdAt(policy.getCreatedAt())
                .updatedAt(policy.getUpdatedAt())
                .build();
    }

    public ConversationSlaResponse toResponse(ConversationSla sla, List<ConversationSlaTarget> targets) {
        return ConversationSlaResponse.builder()
                .conversationId(sla.getConversationId())
                .policyId(sla.getPolicyId())
                .policyName(sla.getPolicyName())
                .removed(sla.isRemoved())
                .attachedAt(sla.getAttachedAt())
                .removedAt(sla.getRemovedAt())
                .targets(targets.stream().map(this::toResponse).toList())
                .build();
    }

    public ConversationSlaResponse.Target toResponse(ConversationSlaTarget target) {
        return ConversationSlaResponse.Target.builder()
                .id(target.getId())
                .metric(target.getMetric())
                .status(target.getStatus())
                .targetMinutes(target.getTargetMinutes())
                .businessHoursOnly(target.isBusinessHoursOnly())
                .startedAt(target.getStartedAt())
                .warnAt(target.getWarnAt())
                .dueAt(target.getDueAt())
                .completedAt(target.getCompletedAt())
                .build();
    }
}
