package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.response.ConversationDetailResponse;
import iuh.fit.conversationservice.dto.response.ConversationListResponse;
import iuh.fit.conversationservice.dto.response.ConversationPageResponse;
import iuh.fit.conversationservice.dto.response.TicketSummary;
import iuh.fit.conversationservice.model.Ticket;
import iuh.fit.conversationservice.model.TicketPriority;
import iuh.fit.conversationservice.model.TicketStatus;
import iuh.fit.conversationservice.model.TicketType;
import iuh.fit.conversationservice.repository.TicketRepository;
import iuh.fit.conversationservice.repository.TicketTypeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TicketSummaryService {

    static final List<TicketStatus> OPEN_STATUSES =
            List.of(TicketStatus.SUBMITTED, TicketStatus.IN_PROGRESS, TicketStatus.WAITING_ON_CUSTOMER);

    private final TicketRepository ticketRepository;
    private final TicketTypeRepository typeRepository;

    public org.springframework.data.jpa.domain.Specification<iuh.fit.conversationservice.model.Conversation> ticketScope(
            String status, String typeId, TicketPriority priority) {
        var statuses = parseStatuses(status);
        return (c, q, cb) -> {
            var sub = q.subquery(Integer.class);
            var ticket = sub.from(Ticket.class);
            var match = cb.and(cb.equal(ticket.get("tenantId"), c.get("tenantId")),
                    cb.equal(ticket.get("conversation"), c), ticket.get("status").in(statuses));
            if (blankToNull(typeId) != null) match = cb.and(match, cb.equal(ticket.get("type").get("id"), typeId.trim()));
            if (priority != null) match = cb.and(match, cb.equal(ticket.get("priority"), priority));
            sub.select(cb.literal(1)).where(match);
            return cb.exists(sub);
        };
    }

    @Transactional(readOnly = true)
    public Object attach(Object result) {
        if (result instanceof ConversationPageResponse page && page.getConversations() != null) {
            attachToList(page.getConversations());
        } else if (result instanceof List<?> list) {
            attachToList(list.stream()
                    .filter(ConversationListResponse.class::isInstance)
                    .map(ConversationListResponse.class::cast)
                    .toList());
        } else if (result instanceof ConversationDetailResponse detail && detail.getId() != null) {
            detail.setTicket(summarize(List.of(detail.getId())).get(detail.getId()));
        }
        return result;
    }

    @Transactional(readOnly = true)
    public Map<String, TicketSummary> summarize(Collection<String> conversationIds) {
        if (conversationIds.isEmpty()) {
            return Map.of();
        }
        List<Ticket> tickets = ticketRepository.findByConversationIdIn(conversationIds);
        if (tickets.isEmpty()) {
            return Map.of();
        }
        Set<String> typeIds = tickets.stream().map(Ticket::getTypeId).collect(Collectors.toSet());
        Map<String, TicketType> types = typeRepository.findAllById(typeIds).stream()
                .collect(Collectors.toMap(TicketType::getId, Function.identity()));
        return tickets.stream().collect(Collectors.toMap(Ticket::getConversationId,
                ticket -> toSummary(ticket, types.get(ticket.getTypeId()))));
    }

    @Transactional(readOnly = true)
    public Page<String> ticketConversationIds(String tenantId, InboxAccessService.Requester requester, String status,
                                              String typeId, TicketPriority priority, int page, int size) {
        return ticketRepository.findConversationIds(tenantId, parseStatuses(status), blankToNull(typeId), priority,
                !requester.admin(), requester.hasMemberId() ? requester.memberId() : null,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
    }

    @Transactional(readOnly = true)
    public int countOpen(String tenantId, InboxAccessService.Requester requester) {
        if (tenantId == null || tenantId.isBlank()) {
            return 0;
        }
        return (int) ticketRepository.countVisible(tenantId, OPEN_STATUSES, !requester.admin(),
                requester.hasMemberId() ? requester.memberId() : null);
    }

    static List<TicketStatus> parseStatuses(String status) {
        if (status == null || status.isBlank() || "OPEN".equalsIgnoreCase(status)) {
            return OPEN_STATUSES;
        }
        if ("ALL".equalsIgnoreCase(status)) {
            return List.of(TicketStatus.values());
        }
        try {
            return List.of(TicketStatus.valueOf(status.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            return OPEN_STATUSES;
        }
    }

    private void attachToList(List<ConversationListResponse> items) {
        Set<String> ids = items.stream().map(ConversationListResponse::getId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<String, TicketSummary> summaries = summarize(ids);
        items.forEach(item -> item.setTicket(summaries.get(item.getId())));
    }

    private static TicketSummary toSummary(Ticket ticket, TicketType type) {
        return TicketSummary.builder()
                .id(ticket.getId())
                .number(ticket.getNumber())
                .status(ticket.getStatus())
                .priority(ticket.getPriority())
                .typeId(ticket.getTypeId())
                .typeName(type != null ? type.getName() : null)
                .typeIcon(type != null ? type.getIcon() : null)
                .title(ticket.getTitle())
                .build();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
