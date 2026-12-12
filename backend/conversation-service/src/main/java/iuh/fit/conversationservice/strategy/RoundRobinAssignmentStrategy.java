package iuh.fit.conversationservice.strategy;

import iuh.fit.conversationservice.model.*;
import iuh.fit.conversationservice.repository.ConversationRepository;
import iuh.fit.conversationservice.repository.TeamInboxMemberRepository;
import iuh.fit.conversationservice.service.PlanEntitlementGuard;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

@Slf4j
@Component
public class RoundRobinAssignmentStrategy implements AssignmentStrategy {

    private final TeamInboxMemberRepository memberRepository;
    private final ConversationRepository conversationRepository;
    private final StringRedisTemplate redisTemplate;
    private final PlanEntitlementGuard planEntitlementGuard;

    public RoundRobinAssignmentStrategy(TeamInboxMemberRepository memberRepository,
            ConversationRepository conversationRepository,
            StringRedisTemplate redisTemplate) {
        this(memberRepository, conversationRepository, redisTemplate, null);
    }

    @Autowired
    public RoundRobinAssignmentStrategy(TeamInboxMemberRepository memberRepository,
            ConversationRepository conversationRepository,
            StringRedisTemplate redisTemplate,
            PlanEntitlementGuard planEntitlementGuard) {
        this.memberRepository = memberRepository;
        this.conversationRepository = conversationRepository;
        this.redisTemplate = redisTemplate;
        this.planEntitlementGuard = planEntitlementGuard;
    }
    // Prefix cho Redis key lưu con trỏ xoay vòng
    private static final String RR_POINTER_PREFIX = "assignment:rr:pointer:";
    private static final String PRESENCE_KEY_PREFIX = "presence:user:";

    @Override
    public AssignmentMethod getMethod() {
        return AssignmentMethod.ROUND_ROBIN;
    }

    @Override
    public Optional<String> selectAgent(TeamInbox inbox, Conversation conversation) {
        List<TeamInboxMember> members = memberRepository.findByInboxId(inbox.getId())
                .stream()
                .filter(m -> InboxRole.AGENT.equals(m.getRoleInInbox()))
                .sorted(TeamInboxMember.ROUND_ROBIN_ORDER)
                .toList();

        if (members.isEmpty()) {
            return Optional.empty();
        }

        boolean enforceLimits = planEntitlementGuard == null
                || planEntitlementGuard.hasFeature(inbox.getTenantId(), "ASSIGNMENT_LIMITS");
        int maxLimit = (enforceLimits && inbox.getMaxAssignmentLimit() != null && inbox.getMaxAssignmentLimit() > 0)
                ? inbox.getMaxAssignmentLimit()
                : Integer.MAX_VALUE;

        String redisKey = RR_POINTER_PREFIX + inbox.getId();
        Long pointer = redisTemplate.opsForValue().increment(redisKey);
        if (pointer == null)
            pointer = 0L;

        int size = members.size();
        for (int attempt = 0; attempt < size; attempt++) {
            int index = (int) (Math.abs(pointer + attempt) % size);
            TeamInboxMember candidate = members.get(index);

            String status = redisTemplate.opsForValue().get(PRESENCE_KEY_PREFIX + candidate.getMemberId() + ":status");

            boolean available = "ONLINE".equalsIgnoreCase(status)
                    || (inbox.isIgnoreAwayStatus() && "AWAY".equalsIgnoreCase(status));

            if (!available) {
                log.info("RoundRobin: skipping agent={} because status={}", candidate.getMemberId(), status);
                continue;
            }
            long activeCount = conversationRepository.countByAssignedAgentIdAndInboxIdAndStatusNot(
                    candidate.getMemberId(), inbox.getId(), ConversationStatus.RESOLVED);
            if (activeCount < maxLimit) {
                log.info("RoundRobin selected agent={} for inbox={} (active={}/max={})",
                        candidate.getMemberId(), inbox.getId(), activeCount, maxLimit);
                return Optional.of(candidate.getMemberId());
            }
        }

        // Tất cả Agent đều đã đầy tải
        log.warn("RoundRobin: All agents at capacity for inbox={}", inbox.getId());
        return Optional.empty();
    }
}
