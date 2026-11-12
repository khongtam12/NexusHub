package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.response.TicketResponse;
import iuh.fit.conversationservice.dto.response.TicketTypeResponse;
import iuh.fit.conversationservice.model.Ticket;
import iuh.fit.conversationservice.model.TicketType;
import iuh.fit.conversationservice.repository.TicketTypeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class TicketPresenter {

    static final String EVENT_NAME = "ticket.updated";

    private final TicketTypeRepository typeRepository;
    private final TicketFieldValidator fieldValidator;
    private final ConversationRealtimeOutbox realtimeOutbox;

    public TicketResponse toResponse(Ticket ticket) {
        return toResponse(ticket, typeRepository.findById(ticket.getTypeId()).orElse(null));
    }

    public TicketResponse toResponse(Ticket ticket, TicketType type) {
        return TicketResponse.builder()
                .id(ticket.getId())
                .conversationId(ticket.getConversationId())
                .number(ticket.getNumber())
                .typeId(ticket.getTypeId())
                .typeName(type != null ? type.getName() : null)
                .typeIcon(type != null ? type.getIcon() : null)
                .title(ticket.getTitle())
                .description(ticket.getDescription())
                .status(ticket.getStatus())
                .priority(ticket.getPriority())
                .fieldValues(ticket.getFieldValues() == null ? Map.of() : new LinkedHashMap<>(ticket.getFieldValues()))
                .missingRequiredFields(type != null ? fieldValidator.missingRequired(type.getFields(), ticket.getFieldValues()) : List.of())
                .source(ticket.getSource())
                .createdBy(ticket.getCreatedBy())
                .createdAt(ticket.getCreatedAt())
                .updatedAt(ticket.getUpdatedAt())
                .resolvedAt(ticket.getResolvedAt())
                .build();
    }

    public TicketTypeResponse toResponse(TicketType type) {
        return TicketTypeResponse.builder()
                .id(type.getId())
                .name(type.getName())
                .icon(type.getIcon())
                .description(type.getDescription())
                .active(type.isActive())
                .fields(type.getFields() == null ? List.of() : new ArrayList<>(type.getFields()))
                .createdAt(type.getCreatedAt())
                .updatedAt(type.getUpdatedAt())
                .build();
    }

    public void publish(Ticket ticket) {
        realtimeOutbox.publishConversationUpdated(ticket.getTenantId(), ticket.getConversationId(), EVENT_NAME,
                Map.of("ticket", toResponse(ticket)));
    }

    public void publishDeleted(Ticket ticket) {
        Map<String, Object> data = new HashMap<>();
        data.put("ticket", null);
        realtimeOutbox.publishConversationUpdated(ticket.getTenantId(), ticket.getConversationId(), EVENT_NAME, data);
    }
}
