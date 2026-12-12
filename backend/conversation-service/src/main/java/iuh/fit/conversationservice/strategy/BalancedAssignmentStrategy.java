package iuh.fit.conversationservice.strategy;

import iuh.fit.conversationservice.dto.projection.AgentWorkloadProjection;
import iuh.fit.conversationservice.model.*;
import iuh.fit.conversationservice.repository.ConversationRepository;
import iuh.fit.conversationservice.repository.TeamInboxMemberRepository;
import iuh.fit.conversationservice.service.PlanEntitlementGuard;
import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Component
public class BalancedAssignmentStrategy implements AssignmentStrategy {

        private final TeamInboxMemberRepository memberRepository;
        private final ConversationRepository conversationRepository;
        private final StringRedisTemplate redisTemplate;
        private final PlanEntitlementGuard planEntitlementGuard;

        public BalancedAssignmentStrategy(TeamInboxMemberRepository memberRepository,
                        ConversationRepository conversationRepository,
                        StringRedisTemplate redisTemplate) {
                this(memberRepository, conversationRepository, redisTemplate, null);
        }

        @Autowired
        public BalancedAssignmentStrategy(TeamInboxMemberRepository memberRepository,
                        ConversationRepository conversationRepository,
                        StringRedisTemplate redisTemplate,
                        PlanEntitlementGuard planEntitlementGuard) {
                this.memberRepository = memberRepository;
                this.conversationRepository = conversationRepository;
                this.redisTemplate = redisTemplate;
                this.planEntitlementGuard = planEntitlementGuard;
        }
        private static final String PRESENCE_KEY_PREFIX = "presence:user:";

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

                boolean enforceLimits = planEntitlementGuard == null
                                || planEntitlementGuard.hasFeature(inbox.getTenantId(), "ASSIGNMENT_LIMITS");
                int maxLimit = (enforceLimits && inbox.getMaxAssignmentLimit() != null && inbox.getMaxAssignmentLimit() > 0)
                                ? inbox.getMaxAssignmentLimit()
                                : Integer.MAX_VALUE;

                List<String> memberIds = allMembers.stream()
                                .map(TeamInboxMember::getMemberId)
                                .toList();

                Map<String, Long> workloadMap = conversationRepository
                                .countActiveConversationsByAgentIdsAndInbox(memberIds, inbox.getId())
                                .stream()
                                .collect(Collectors.toMap(
                                                AgentWorkloadProjection::getAgentId,
                                                AgentWorkloadProjection::getActiveCount));

                Optional<String> primaryResult = findLeastLoadedAgent(
                                allMembers.stream().filter(TeamInboxMember::isPrimary).toList(),
                                workloadMap, maxLimit, inbox.isIgnoreAwayStatus());

                if (primaryResult.isPresent()) {
                        return primaryResult;
                }

                Optional<String> secondaryResult = findLeastLoadedAgent(
                                allMembers.stream().filter(m -> !m.isPrimary()).toList(),
                                workloadMap, maxLimit, inbox.isIgnoreAwayStatus());

                if (secondaryResult.isPresent()) {
                        return secondaryResult;
                }

                log.warn("Balanced: All agents at capacity for inbox={}", inbox.getId());
                return Optional.empty();
        }

        private Optional<String> findLeastLoadedAgent(
                        List<TeamInboxMember> members,
                        Map<String, Long> workloadMap,
                        int maxLimit,
                        boolean ignoreAwayStatus) {

                if (members.isEmpty()) {
                        return Optional.empty();
                }

                return members.stream()
                                .filter(m -> workloadMap.getOrDefault(m.getMemberId(), 0L) < maxLimit)
                                .filter(m -> {
                                        String status = redisTemplate.opsForValue()
                                                        .get(PRESENCE_KEY_PREFIX + m.getMemberId() + ":status");
                                        boolean available = "ONLINE".equalsIgnoreCase(status)
                                                        || (ignoreAwayStatus && "AWAY".equalsIgnoreCase(status));
                                        if (!available) {
                                                log.info("Balanced: skipping agent={} because status={}",
                                                                m.getMemberId(), status);
                                        }
                                        return available;
                                })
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
