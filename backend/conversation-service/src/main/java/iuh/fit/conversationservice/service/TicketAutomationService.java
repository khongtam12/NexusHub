package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.model.Ticket;
import iuh.fit.conversationservice.model.TicketStatus;
import iuh.fit.conversationservice.repository.TicketRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.Objects;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class TicketAutomationService {

    private static final String AUTOMATED_SENDER_PREFIX = "system:";

    private final TicketRepository ticketRepository;
    private final TicketPresenter presenter;
    private final Clock clock;

    public void onTransition(Conversation conversation, ConversationStatus fromStatus, String fromAssignee) {
        Optional<Ticket> found = ticketRepository.findByConversationId(conversation.getId());
        if (found.isEmpty()) {
            return;
        }
        Ticket ticket = found.get();
        ConversationStatus toStatus = conversation.getStatus();
        TicketStatus next = null;

        if (toStatus == ConversationStatus.RESOLVED) {
            if (ticket.getStatus() != TicketStatus.RESOLVED) {
                next = TicketStatus.RESOLVED;
            }
        } else if (fromStatus == ConversationStatus.RESOLVED && ticket.getStatus() == TicketStatus.RESOLVED) {
            next = TicketStatus.IN_PROGRESS;
        } else if (ticket.getStatus() == TicketStatus.SUBMITTED && newlyAssigned(conversation, fromAssignee)) {
            next = TicketStatus.IN_PROGRESS;
        } else if (ticket.getStatus() == TicketStatus.IN_PROGRESS && returnedToQueue(conversation, fromAssignee)) {
            next = TicketStatus.SUBMITTED;
        }
        apply(ticket, next);
    }

    public void onMessage(Conversation conversation, String senderType, String senderId) {
        if (senderType == null) {
            return;
        }
        Optional<Ticket> found = ticketRepository.findByConversationId(conversation.getId());
        if (found.isEmpty()) {
            return;
        }
        Ticket ticket = found.get();
        String sender = senderType.toUpperCase();
        TicketStatus next = null;
        if ("AGENT".equals(sender) && !isAutomated(senderId) && ticket.getStatus() == TicketStatus.SUBMITTED) {
            next = TicketStatus.IN_PROGRESS;
        } else if ("CUSTOMER".equals(sender) && ticket.getStatus() == TicketStatus.WAITING_ON_CUSTOMER) {
            next = TicketStatus.IN_PROGRESS;
        }
        apply(ticket, next);
    }

    private void apply(Ticket ticket, TicketStatus next) {
        if (next == null) {
            return;
        }
        ticket.setStatus(next);
        ticket.setResolvedAt(next == TicketStatus.RESOLVED ? clock.instant() : null);
        ticket.setUpdatedAt(clock.instant());
        ticketRepository.save(ticket);
        presenter.publish(ticket);
    }

    private static boolean newlyAssigned(Conversation conversation, String fromAssignee) {
        String toAssignee = normalize(conversation.getAssignedAgentId());
        return toAssignee != null && !Objects.equals(toAssignee, normalize(fromAssignee));
    }

    private static boolean returnedToQueue(Conversation conversation, String fromAssignee) {
        return conversation.getStatus() == ConversationStatus.PENDING_AGENT
                && normalize(conversation.getAssignedAgentId()) == null
                && normalize(fromAssignee) != null;
    }

    private static String normalize(String agentId) {
        return agentId == null || agentId.isBlank() ? null : agentId;
    }

    private static boolean isAutomated(String senderId) {
        return senderId != null && senderId.startsWith(AUTOMATED_SENDER_PREFIX);
    }
}
