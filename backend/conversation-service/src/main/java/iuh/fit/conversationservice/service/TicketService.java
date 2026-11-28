package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.request.ChangeTicketTypeRequest;
import iuh.fit.conversationservice.dto.request.CreateTicketRequest;
import iuh.fit.conversationservice.dto.request.UpdateConversationStatusRequest;
import iuh.fit.conversationservice.dto.request.UpdateTicketRequest;
import iuh.fit.conversationservice.dto.response.TicketResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.model.*;
import iuh.fit.conversationservice.repository.ConversationRepository;
import iuh.fit.conversationservice.repository.TicketCounterRepository;
import iuh.fit.conversationservice.repository.TicketRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class TicketService {

    static final int MAX_TITLE_LENGTH = 200;
    static final int MAX_DESCRIPTION_LENGTH = 5000;

    private final TicketRepository ticketRepository;
    private final TicketCounterRepository counterRepository;
    private final TicketTypeService typeService;
    private final ConversationRepository conversationRepository;
    private final ConversationService conversationService;
    private final TicketFieldValidator fieldValidator;
    private final TicketPresenter presenter;
    private final InboxAccessService inboxAccessService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public TicketResponse getByConversation(String tenantId, String conversationId) {
        requireConversation(tenantId, conversationId);
        return ticketRepository.findByConversationId(conversationId).map(presenter::toResponse).orElse(null);
    }

    @Transactional
    public TicketResponse create(String tenantId, String userId, String conversationId, CreateTicketRequest request) {
        Conversation conversation = conversationRepository.findByIdAndTenantIdForUpdate(conversationId, tenantId)
                .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_EXISTED));
        requireAccess(tenantId, userId, conversation);
        if (request == null) {
            throw new AppException(ErrorCode.TICKET_TITLE_REQUIRED);
        }
        TicketType type = typeService.find(tenantId, request.getTypeId() == null ? "" : request.getTypeId());
        if (!type.isActive()) {
            throw new AppException(ErrorCode.TICKET_TYPE_INACTIVE);
        }
        String title = normalizeTitle(request.getTitle());
        String description = normalizeDescription(request.getDescription());
        Map<String, Object> values = fieldValidator.normalizeValues(type.getFields(), request.getFieldValues(), true);
        TicketStatus status = request.getStatus() != null ? request.getStatus() : defaultStatus(conversation);

        Ticket ticket = insert(conversation, type, title, description,
                request.getPriority() != null ? request.getPriority() : TicketPriority.NORMAL,
                status, values, TicketSource.AGENT, userId);
        syncConversation(ticket, conversation);
        presenter.publish(ticket);
        return presenter.toResponse(ticket, type);
    }

    public TicketResponse createFromInboundEmail(Conversation conversation, Map<String, Object> channelConfig, String subject) {
        if (channelConfig == null || !isTrue(channelConfig.get("convertToTickets"))) {
            return null;
        }
        Object typeId = channelConfig.get("defaultTicketType");
        if (!(typeId instanceof String id) || id.isBlank()) {
            log.warn("convertToTickets is on but no default ticket type is set tenantId={}", conversation.getTenantId());
            return null;
        }
        return createAutomatically(conversation, id.trim(), subject);
    }

    public TicketResponse createAutomatically(Conversation conversation, String typeId, String title) {
        if (ticketRepository.findByConversationId(conversation.getId()).isPresent()) {
            return null;
        }
        TicketType type = typeService.findOptional(conversation.getTenantId(), typeId).orElse(null);
        if (type == null || !type.isActive()) {
            log.warn("Skip automatic ticket: ticket type {} missing or inactive tenantId={} conversationId={}",
                    typeId, conversation.getTenantId(), conversation.getId());
            return null;
        }
        String safeTitle = title == null || title.isBlank() ? "Ticket mới" : title.trim();
        if (safeTitle.length() > MAX_TITLE_LENGTH) {
            safeTitle = safeTitle.substring(0, MAX_TITLE_LENGTH);
        }
        Ticket ticket = insert(conversation, type, safeTitle, null, TicketPriority.NORMAL,
                defaultStatus(conversation), Map.of(), TicketSource.EMAIL_AUTO, null);
        presenter.publish(ticket);
        return presenter.toResponse(ticket, type);
    }

    @Transactional
    public TicketResponse update(String tenantId, String userId, String ticketId, UpdateTicketRequest request) {
        Ticket ticket = find(tenantId, ticketId);
        requireAccess(tenantId, userId, ticket.getConversation());
        TicketType type = typeService.find(tenantId, ticket.getTypeId());
        if (request == null) {
            return presenter.toResponse(ticket, type);
        }
        if (request.getTitle() != null) {
            ticket.setTitle(normalizeTitle(request.getTitle()));
        }
        if (request.getDescription() != null) {
            ticket.setDescription(normalizeDescription(request.getDescription()));
        }
        if (request.getPriority() != null) {
            ticket.setPriority(request.getPriority());
        }
        if (request.getFieldValues() != null) {
            Map<String, Object> values = new LinkedHashMap<>(
                    fieldValidator.normalizeValues(type.getFields(), request.getFieldValues(), true,
                            ticket.getFieldValues()));
            Set<String> definedKeys = new HashSet<>();
            type.getFields().forEach(field -> definedKeys.add(field.getKey()));
            if (ticket.getFieldValues() != null) {
                ticket.getFieldValues().forEach((key, value) -> {
                    if (!definedKeys.contains(key)) {
                        values.put(key, value);
                    }
                });
            }
            ticket.setFieldValues(values);
        }
        if (request.getStatus() != null && request.getStatus() != ticket.getStatus()) {
            setStatus(ticket, request.getStatus());
        }
        ticket.setUpdatedAt(clock.instant());
        ticketRepository.save(ticket);
        syncConversation(ticket, requireConversation(tenantId, ticket.getConversationId()));
        presenter.publish(ticket);
        return presenter.toResponse(ticket, type);
    }

    @Transactional
    public void delete(String tenantId, String userId, String ticketId) {
        Ticket ticket = find(tenantId, ticketId);
        requireAccess(tenantId, userId, ticket.getConversation());
        ticketRepository.delete(ticket);
        presenter.publishDeleted(ticket);
        log.info("Deleted ticket #{} id={} conversationId={} tenantId={}",
                ticket.getNumber(), ticket.getId(), ticket.getConversationId(), tenantId);
    }

    @Transactional
    public TicketResponse changeType(String tenantId, String userId, String ticketId, ChangeTicketTypeRequest request) {
        Ticket ticket = find(tenantId, ticketId);
        requireAccess(tenantId, userId, ticket.getConversation());
        TicketType current = typeService.find(tenantId, ticket.getTypeId());
        TicketType target = typeService.find(tenantId, request == null || request.getTypeId() == null ? "" : request.getTypeId());
        if (target.getId().equals(current.getId())) {
            return presenter.toResponse(ticket, current);
        }
        if (!target.isActive()) {
            throw new AppException(ErrorCode.TICKET_TYPE_INACTIVE);
        }
        ticket.setFieldValues(fieldValidator.mapValues(current.getFields(), ticket.getFieldValues(), target.getFields()));
        ticket.setType(target);
        ticket.setUpdatedAt(clock.instant());
        ticketRepository.save(ticket);
        presenter.publish(ticket);
        return presenter.toResponse(ticket, target);
    }


    private Ticket insert(Conversation conversation, TicketType type, String title, String description,
                          TicketPriority priority, TicketStatus status, Map<String, Object> values,
                          TicketSource source, String userId) {
        if (ticketRepository.findByConversationId(conversation.getId()).isPresent()) {
            throw new AppException(ErrorCode.TICKET_ALREADY_EXISTS);
        }
        Instant now = clock.instant();
        Ticket ticket = Ticket.builder()
                .tenantId(conversation.getTenantId())
                .conversation(conversation)
                .number(counterRepository.nextNumber(conversation.getTenantId()))
                .type(type)
                .title(title)
                .description(description)
                .priority(priority)
                .status(status)
                .fieldValues(new LinkedHashMap<>(values))
                .source(source)
                .createdBy(userId)
                .createdAt(now)
                .updatedAt(now)
                .resolvedAt(status == TicketStatus.RESOLVED ? now : null)
                .build();
        return ticketRepository.save(ticket);
    }

    private void setStatus(Ticket ticket, TicketStatus status) {
        ticket.setStatus(status);
        ticket.setResolvedAt(status == TicketStatus.RESOLVED ? clock.instant() : null);
    }

    private void syncConversation(Ticket ticket, Conversation conversation) {
        boolean conversationResolved = conversation.getStatus() == ConversationStatus.RESOLVED;
        if (ticket.getStatus() == TicketStatus.RESOLVED && !conversationResolved) {
            conversationService.updateStatus(conversation.getId(), UpdateConversationStatusRequest.builder()
                    .toStatus(ConversationStatus.RESOLVED)
                    .trigger(StateTrigger.AGENT_RESOLVE)
                    .reason("Ticket #" + ticket.getNumber() + " đã xử lý")
                    .build());
        } else if (ticket.getStatus() != TicketStatus.RESOLVED && conversationResolved) {
            boolean assigned = conversation.getAssignedAgentId() != null && !conversation.getAssignedAgentId().isBlank();
            conversationService.updateStatus(conversation.getId(), UpdateConversationStatusRequest.builder()
                    .toStatus(assigned ? ConversationStatus.AGENT_HANDLED : ConversationStatus.PENDING_AGENT)
                    .trigger(assigned ? StateTrigger.AGENT_TAKE_OVER : StateTrigger.AGENT_RETURN_TO_QUEUE)
                    .reason("Mở lại ticket #" + ticket.getNumber())
                    .build());
        }
    }

    private static TicketStatus defaultStatus(Conversation conversation) {
        if (conversation.getStatus() == ConversationStatus.RESOLVED) {
            return TicketStatus.RESOLVED;
        }
        boolean assigned = conversation.getAssignedAgentId() != null && !conversation.getAssignedAgentId().isBlank();
        return assigned ? TicketStatus.IN_PROGRESS : TicketStatus.SUBMITTED;
    }

    private void requireAccess(String tenantId, String userId, Conversation conversation) {
        if (!inboxAccessService.canHandle(inboxAccessService.resolve(tenantId, userId), conversation)) {
            throw new AppException(ErrorCode.TICKET_ACCESS_DENIED);
        }
    }

    private Ticket find(String tenantId, String ticketId) {
        return ticketRepository.findByIdAndTenantId(ticketId, tenantId)
                .orElseThrow(() -> new AppException(ErrorCode.TICKET_NOT_FOUND));
    }

    private Conversation requireConversation(String tenantId, String conversationId) {
        return conversationRepository.findByIdAndTenantId(conversationId, tenantId)
                .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_EXISTED));
    }

    private static boolean isTrue(Object value) {
        return Boolean.TRUE.equals(value) || (value instanceof String s && Boolean.parseBoolean(s.trim()));
    }

    private static String normalizeTitle(String raw) {
        String title = raw == null ? "" : raw.trim();
        if (title.isEmpty()) {
            throw new AppException(ErrorCode.TICKET_TITLE_REQUIRED);
        }
        if (title.length() > MAX_TITLE_LENGTH) {
            throw new AppException(ErrorCode.TICKET_TITLE_TOO_LONG);
        }
        return title;
    }

    private static String normalizeDescription(String raw) {
        if (raw == null) {
            return null;
        }
        String description = raw.strip();
        if (description.isEmpty()) {
            return null;
        }
        if (description.length() > MAX_DESCRIPTION_LENGTH) {
            throw new AppException(ErrorCode.TICKET_DESCRIPTION_TOO_LONG);
        }
        return description;
    }
}
