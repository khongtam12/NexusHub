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
        List<TeamInboxMember> allMembers = memberRepository.findByInboxId(inbox.getId())
                .stream()
                .filter(m -> iuh.fit.conversationservice.model.InboxRole.AGENT.equals(m.getRoleInInbox()))
                .toList();

        if (allMembers.isEmpty()) {
            return Optional.empty();
        }

        int maxLimit = (inbox.getMaxAssignmentLimit() != null && inbox.getMaxAssignmentLimit() > 0)
                ? inbox.getMaxAssignmentLimit()
                : Integer.MAX_VALUE; // Nếu maxLimit = 0 nghĩa là không giới hạn

        List<TeamInboxMember> availablePrimaryMembers = allMembers.stream()
                .filter(TeamInboxMember::isPrimary)
                .filter(m -> {
                    long activeConversations = conversationRepository.countByAssignedAgentIdAndStatusNot(
                            m.getMemberId(), ConversationStatus.RESOLVED);
                    return activeConversations < maxLimit; // 👈 CHƯA QUÁ TẢI
                })
                .toList();

        if (!availablePrimaryMembers.isEmpty()) {
            return availablePrimaryMembers.stream()
                    .min(Comparator.comparingLong(m ->
                            conversationRepository.countByAssignedAgentIdAndStatusNot(m.getMemberId(), ConversationStatus.RESOLVED)))
                    .map(TeamInboxMember::getMemberId);
        }

        List<TeamInboxMember> secondaryMembers = allMembers.stream()
                .filter(m -> !m.isPrimary())
                .toList();

        if (!secondaryMembers.isEmpty()) {
            return secondaryMembers.stream()
                    .min(Comparator.comparingLong(m ->
                            conversationRepository.countByAssignedAgentIdAndStatusNot(m.getMemberId(), ConversationStatus.RESOLVED)))
                    .map(TeamInboxMember::getMemberId);
        }

        return allMembers.stream()
                .filter(TeamInboxMember::isPrimary)
                .min(Comparator.comparingLong(m ->
                        conversationRepository.countByAssignedAgentIdAndStatusNot(m.getMemberId(), ConversationStatus.RESOLVED)))
                .map(TeamInboxMember::getMemberId);
    }
}
