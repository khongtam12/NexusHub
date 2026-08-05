package iuh.fit.conversationservice.strategy;

import iuh.fit.conversationservice.model.AssignmentMethod;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.TeamInbox;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class ManualAssignmentStrategy implements AssignmentStrategy {

    @Override
    public AssignmentMethod getMethod() {
        return AssignmentMethod.MANUAL;
    }

    @Override
    public Optional<String> selectAgent(TeamInbox inbox, Conversation conversation) {
        // Manual assignment does not auto-select an agent
        return Optional.empty();
    }
}
