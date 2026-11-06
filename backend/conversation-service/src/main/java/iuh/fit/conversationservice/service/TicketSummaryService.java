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

/**
 * Thông tin ticket cho các màn hình inbox: tóm tắt ticket trên danh sách/chi tiết hội thoại
 * (gắn theo lô), danh sách và bộ đếm của view Tickets.
 */
@Service
@RequiredArgsConstructor
public class TicketSummaryService {

    /** Bộ lọc trạng thái "đang mở" (mặc định của view Tickets). */
    static final List<TicketStatus> OPEN_STATUSES =
            List.of(TicketStatus.SUBMITTED, TicketStatus.IN_PROGRESS, TicketStatus.WAITING_ON_CUSTOMER);

    private final TicketRepository ticketRepository;
    private final TicketTypeRepository typeRepository;

    /** Gắn ticket vào kết quả của endpoint đọc (trang hội thoại, danh sách, hoặc chi tiết). Kiểu khác thì trả nguyên. */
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

    /** Tóm tắt ticket theo id hội thoại; hội thoại chưa là ticket thì không có trong map. */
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

    /**
     * Một trang id hội thoại cho view Tickets.
     *
     * @param status null hoặc "OPEN" là các trạng thái chưa xử lý xong, "ALL" là mọi trạng thái,
     *               còn lại là tên một TicketStatus.
     */
    @Transactional(readOnly = true)
    public Page<String> ticketConversationIds(String tenantId, String status, String typeId, TicketPriority priority,
                                              int page, int size) {
        return ticketRepository.findConversationIds(tenantId, parseStatuses(status), blankToNull(typeId), priority,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
    }

    /** Số ticket đang mở của workspace (badge của view Tickets). */
    @Transactional(readOnly = true)
    public int countOpen(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return 0;
        }
        return (int) ticketRepository.countByTenantIdAndStatusIn(tenantId, OPEN_STATUSES);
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
