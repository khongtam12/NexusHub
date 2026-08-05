package iuh.fit.conversationservice.strategy;

import iuh.fit.conversationservice.model.AssignmentMethod;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.model.TeamInbox;
import iuh.fit.conversationservice.model.TeamInboxMember;
import iuh.fit.conversationservice.repository.ConversationRepository;
import iuh.fit.conversationservice.repository.TeamInboxMemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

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
        List<TeamInboxMember> members = memberRepository.findByInboxId(inbox.getId())
                .stream()
                .filter(m -> iuh.fit.conversationservice.model.InboxRole.AGENT.equals(m.getRoleInInbox()))
                .toList();

        if (members.isEmpty()) {
            return Optional.empty();
        }

        return members.stream()
                .min(Comparator.comparingLong(m ->
                        conversationRepository.countByAssignedAgentIdAndStatusNot(m.getMemberId(), ConversationStatus.RESOLVED)))
                .map(TeamInboxMember::getMemberId);
    }
}
