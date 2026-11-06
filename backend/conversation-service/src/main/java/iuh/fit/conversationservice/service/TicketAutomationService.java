package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.model.Ticket;
import iuh.fit.conversationservice.model.TicketStatus;
import iuh.fit.conversationservice.repository.TicketRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Optional;

/**
 * Tự động chuyển trạng thái ticket theo sự kiện của hội thoại (docs/tickets-plan.md mục 4):
 * <ul>
 *   <li>Hội thoại RESOLVED (từ bất kỳ đâu) → ticket Đã xử lý.</li>
 *   <li>Hội thoại mở lại → ticket Đang xử lý.</li>
 *   <li>Ticket Mới và hội thoại có người phụ trách, hoặc agent gửi tin → Đang xử lý.</li>
 *   <li>Ticket Chờ khách và khách nhắn lại → Đang xử lý.</li>
 * </ul>
 * Được gọi cùng chỗ với SLA (ConversationTransitionRecorder, RedisMessageSubscriber).
 * Không phụ thuộc ConversationService để tránh phụ thuộc vòng.
 */
@Service
@RequiredArgsConstructor
public class TicketAutomationService {

    private static final String AUTOMATED_SENDER_PREFIX = "system:";

    private final TicketRepository ticketRepository;
    private final TicketPresenter presenter;
    private final Clock clock;

    @Transactional
    public void onTransition(Conversation conversation, ConversationStatus fromStatus) {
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
        } else if (ticket.getStatus() == TicketStatus.SUBMITTED && hasAssignee(conversation)) {
            next = TicketStatus.IN_PROGRESS;
        }
        apply(ticket, next);
    }

    @Transactional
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

    private static boolean hasAssignee(Conversation conversation) {
        return conversation.getAssignedAgentId() != null && !conversation.getAssignedAgentId().isBlank();
    }

    private static boolean isAutomated(String senderId) {
        return senderId != null && senderId.startsWith(AUTOMATED_SENDER_PREFIX);
    }
}
