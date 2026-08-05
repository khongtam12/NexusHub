package iuh.fit.conversationservice.strategy;

import iuh.fit.conversationservice.model.AssignmentMethod;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.TeamInbox;

import java.util.Optional;

public interface AssignmentStrategy {
    AssignmentMethod getMethod();
    Optional<String> selectAgent(TeamInbox inbox, Conversation conversation);
}
