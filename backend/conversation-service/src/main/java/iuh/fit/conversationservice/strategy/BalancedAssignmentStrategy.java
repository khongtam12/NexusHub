package iuh.fit.conversationservice.strategy;

import iuh.fit.conversationservice.dto.projection.AgentWorkloadProjection;
import iuh.fit.conversationservice.model.*;
import iuh.fit.conversationservice.repository.ConversationRepository;
import iuh.fit.conversationservice.repository.TeamInboxMemberRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class BalancedAssignmentStrategy implements AssignmentStrategy {

    private final TeamInboxMemberRepository memberRepository;
    private final ConversationRepository conversationRepository;

    @Override
    public AssignmentMethod getMethod() {
        return AssignmentMethod.BALANCED;
    }

    @Override
    public Optional<String> selectAgent(TeamInbox inbox, Conversation conversation) {
        List<TeamInboxMember> allMembers = memberRepository.findByInboxId(inbox.getId())
                .stream()
                .filter(m -> InboxRole.AGENT.equals(m.getRoleInInbox()))
                .toList();

        if (allMembers.isEmpty()) {
            return Optional.empty();
        }

        int maxLimit = (inbox.getMaxAssignmentLimit() != null && inbox.getMaxAssignmentLimit() > 0)
                ? inbox.getMaxAssignmentLimit()
                : Integer.MAX_VALUE;

        List<String> memberIds = allMembers.stream()
                .map(TeamInboxMember::getMemberId)
                .toList();

        Map<String, Long> workloadMap = conversationRepository
                .countActiveConversationsByAgentIdsAndInbox(memberIds,inbox.getId())
                .stream()
                .collect(Collectors.toMap(
                        AgentWorkloadProjection::getAgentId,
                        AgentWorkloadProjection::getActiveCount
                ));

        Optional<String> primaryResult = findLeastLoadedAgent(
                allMembers.stream().filter(TeamInboxMember::isPrimary).toList(),
                workloadMap, maxLimit);

        if (primaryResult.isPresent()) {
            return primaryResult;
        }

        Optional<String> secondaryResult = findLeastLoadedAgent(
                allMembers.stream().filter(m -> !m.isPrimary()).toList(),
                workloadMap, maxLimit);

        if (secondaryResult.isPresent()) {
            return secondaryResult;
        }

        log.warn("Balanced: All agents at capacity for inbox={}", inbox.getId());
        return Optional.empty();
    }


    private Optional<String> findLeastLoadedAgent(
            List<TeamInboxMember> members,
            Map<String, Long> workloadMap,
            int maxLimit) {

        if (members.isEmpty()) {
            return Optional.empty();
        }

        return members.stream()
                .filter(m -> workloadMap.getOrDefault(m.getMemberId(), 0L) < maxLimit)
                .min(Comparator.comparingLong(m -> workloadMap.getOrDefault(m.getMemberId(), 0L)))
                .map(m -> {
                    log.info("Balanced selected agent={} (active={}/max={})",
                            m.getMemberId(),
                            workloadMap.getOrDefault(m.getMemberId(), 0L),
                            maxLimit);
                    return m.getMemberId();
                });
    }
}
