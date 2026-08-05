package iuh.fit.conversationservice.strategy;

import iuh.fit.conversationservice.model.AssignmentMethod;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.TeamInbox;
import iuh.fit.conversationservice.model.TeamInboxMember;
import iuh.fit.conversationservice.repository.TeamInboxMemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Component
@RequiredArgsConstructor
public class RoundRobinAssignmentStrategy implements AssignmentStrategy {

    private final TeamInboxMemberRepository memberRepository;
    private final Map<String, AtomicInteger> pointerMap = new ConcurrentHashMap<>();

    @Override
    public AssignmentMethod getMethod() {
        return AssignmentMethod.ROUND_ROBIN;
    }

    @Override
    public Optional<String> selectAgent(TeamInbox inbox, Conversation conversation) {
        List<TeamInboxMember> members = memberRepository.findByInboxId(inbox.getId())
                .stream()
                .filter(m -> iuh.fit.conversationservice.model.InboxRole.AGENT.equals(m.getRoleInInbox()))
                .sorted(Comparator.comparing(m -> m.getRoundRobinOrder() != null ? m.getRoundRobinOrder() : 0))
                .toList();

        if (members.isEmpty()) {
            return Optional.empty();
        }

        AtomicInteger pointer = pointerMap.computeIfAbsent(inbox.getId(), id -> new AtomicInteger(0));
        int index = Math.abs(pointer.getAndIncrement() % members.size());

        return Optional.of(members.get(index).getMemberId());
    }
}
