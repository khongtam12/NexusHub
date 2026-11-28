package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.common.TicketFieldDefinition;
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
import iuh.fit.conversationservice.repository.TicketTypeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class TicketServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-02T03:00:00Z");

    private final TicketRepository ticketRepository = mock(TicketRepository.class);
    private final TicketCounterRepository counterRepository = mock(TicketCounterRepository.class);
    private final TicketTypeRepository typeRepository = mock(TicketTypeRepository.class);
    private final ConversationRepository conversationRepository = mock(ConversationRepository.class);
    private final ConversationService conversationService = mock(ConversationService.class);
    private final ConversationRealtimeOutbox outbox = mock(ConversationRealtimeOutbox.class);
    private final TicketFieldValidator validator = new TicketFieldValidator();
    private final TicketPresenter presenter = new TicketPresenter(validator, outbox);
    private final TicketTypeService typeService =
            new TicketTypeService(typeRepository, ticketRepository, validator, presenter);
    private final InboxAccessService inboxAccessService = mock(InboxAccessService.class);
    private final InboxAccessService.Requester requester = new InboxAccessService.Requester("m-1", false);
    private final TicketService service = new TicketService(ticketRepository, counterRepository, typeService,
            conversationRepository, conversationService, validator, presenter, inboxAccessService,
            Clock.fixed(NOW, ZoneOffset.UTC));

    private Conversation conversation;
    private TicketType refund;
    private TicketType bug;

    @BeforeEach
    void setUp() {
        conversation = Conversation.builder().id("c-1").tenantId("t-1").status(ConversationStatus.PENDING_AGENT).build();
        refund = TicketType.builder().id("tt-refund").tenantId("t-1").name("Hoàn tiền").icon("💸").active(true)
                .fields(new ArrayList<>(List.of(
                        field("f_order", "Mã đơn", TicketFieldType.TEXT, true),
                        field("f_amount", "Số tiền", TicketFieldType.NUMBER, false))))
                .build();
        bug = TicketType.builder().id("tt-bug").tenantId("t-1").name("Báo lỗi").active(true)
                .fields(new ArrayList<>(List.of(
                        field("f_b_order", "Mã đơn", TicketFieldType.TEXT, false),
                        field("f_b_device", "Thiết bị", TicketFieldType.TEXT, true))))
                .build();
        when(conversationRepository.findByIdAndTenantId("c-1", "t-1")).thenReturn(Optional.of(conversation));
        when(conversationRepository.findByIdAndTenantIdForUpdate("c-1", "t-1")).thenReturn(Optional.of(conversation));
        when(inboxAccessService.resolve("t-1", "u-1")).thenReturn(requester);
        when(inboxAccessService.canHandle(eq(requester), any())).thenReturn(true);
        for (TicketType type : List.of(refund, bug)) {
            when(typeRepository.findByIdAndTenantId(type.getId(), "t-1")).thenReturn(Optional.of(type));
        }
        when(ticketRepository.findByConversationId("c-1")).thenReturn(Optional.empty());
        when(counterRepository.nextNumber("t-1")).thenReturn(1024L);
        when(ticketRepository.save(any())).thenAnswer(inv -> {
            Ticket t = inv.getArgument(0);
            if (t.getId() == null) {
                t.setId("k-1");
            }
            return t;
        });
    }

    private static TicketFieldDefinition field(String key, String label, TicketFieldType type, boolean required) {
        return TicketFieldDefinition.builder().key(key).label(label).type(type).required(required).build();
    }

    private CreateTicketRequest createRequest() {
        CreateTicketRequest request = new CreateTicketRequest();
        request.setTypeId("tt-refund");
        request.setTitle("  Hoàn tiền đơn A123 ");
        request.setFieldValues(new HashMap<>(Map.of("f_order", "A123", "f_amount", 150000)));
        return request;
    }

    private Ticket existing(TicketStatus status) {
        Ticket ticket = Ticket.builder().id("k-1").tenantId("t-1").conversation(Conversation.builder().id("c-1").build()).number(1024)
                .type(refund).title("Hoàn tiền").status(status).source(TicketSource.AGENT)
                .fieldValues(new LinkedHashMap<>(Map.of("f_order", "A123", "f_amount", 5))).build();
        when(ticketRepository.findByIdAndTenantId("k-1", "t-1")).thenReturn(Optional.of(ticket));
        return ticket;
    }

    @Test
    void teammateOutsideTheInboxCannotChangeTheTicket() {
        existing(TicketStatus.IN_PROGRESS);
        when(inboxAccessService.canHandle(eq(requester), any())).thenReturn(false);
        UpdateTicketRequest request = new UpdateTicketRequest();
        request.setStatus(TicketStatus.RESOLVED);

        assertError(() -> service.update("t-1", "u-1", "k-1", request), ErrorCode.TICKET_ACCESS_DENIED);
        assertError(() -> service.delete("t-1", "u-1", "k-1"), ErrorCode.TICKET_ACCESS_DENIED);
        assertError(() -> service.create("t-1", "u-1", "c-1", createRequest()), ErrorCode.TICKET_ACCESS_DENIED);
        verify(ticketRepository, never()).save(any());
        verify(ticketRepository, never()).delete(any());
    }

    @Test
    void ticketKeepsSelectValueRemovedFromTheTypeWhenItIsNotChanged() {
        refund.getFields().add(TicketFieldDefinition.builder().key("f_reason").label("Lý do")
                .type(TicketFieldType.SELECT).options(new ArrayList<>(List.of("Hàng lỗi"))).build());
        Ticket ticket = existing(TicketStatus.IN_PROGRESS);
        ticket.getFieldValues().put("f_reason", "Giao trễ");
        when(conversationRepository.findByIdAndTenantId("c-1", "t-1")).thenReturn(Optional.of(conversation));
        UpdateTicketRequest request = new UpdateTicketRequest();
        request.setFieldValues(new HashMap<>(Map.of("f_order", "B456", "f_amount", 5, "f_reason", "Giao trễ")));

        service.update("t-1", "u-1", "k-1", request);

        assertThat(ticket.getFieldValues()).containsEntry("f_order", "B456").containsEntry("f_reason", "Giao trễ");
    }

    private static void assertError(Runnable call, ErrorCode expected) {
        assertThatThrownBy(call::run).isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode()).isEqualTo(expected);
    }

    @Test
    void createAssignsNumberDefaultsAndPublishes() {
        TicketResponse response = service.create("t-1", "u-1", "c-1", createRequest());

        assertThat(response.getNumber()).isEqualTo(1024);
        assertThat(response.getTitle()).isEqualTo("Hoàn tiền đơn A123");
        assertThat(response.getStatus()).isEqualTo(TicketStatus.SUBMITTED);
        assertThat(response.getPriority()).isEqualTo(TicketPriority.NORMAL);
        assertThat(response.getSource()).isEqualTo(TicketSource.AGENT);
        assertThat(response.getTypeName()).isEqualTo("Hoàn tiền");
        assertThat(response.getMissingRequiredFields()).isEmpty();
        assertThat(response.getCreatedBy()).isEqualTo("u-1");
        verify(outbox).publishConversationUpdated(eq("t-1"), eq("c-1"), eq("ticket.updated"), any());
        verifyNoInteractions(conversationService);
    }

    @Test
    void createOnAssignedConversationStartsInProgress() {
        conversation.setAssignedAgentId("agent-1");
        assertThat(service.create("t-1", "u-1", "c-1", createRequest()).getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
    }

    @Test
    void createRejectsInvalidInput() {
        when(ticketRepository.findByConversationId("c-1")).thenReturn(Optional.of(new Ticket()));
        assertError(() -> service.create("t-1", "u-1", "c-1", createRequest()), ErrorCode.TICKET_ALREADY_EXISTS);
        when(ticketRepository.findByConversationId("c-1")).thenReturn(Optional.empty());

        CreateTicketRequest missing = createRequest();
        missing.setFieldValues(Map.of("f_amount", 1));
        assertError(() -> service.create("t-1", "u-1", "c-1", missing), ErrorCode.TICKET_REQUIRED_FIELDS_MISSING);

        CreateTicketRequest blankTitle = createRequest();
        blankTitle.setTitle(" ");
        assertError(() -> service.create("t-1", "u-1", "c-1", blankTitle), ErrorCode.TICKET_TITLE_REQUIRED);

        refund.setActive(false);
        assertError(() -> service.create("t-1", "u-1", "c-1", createRequest()), ErrorCode.TICKET_TYPE_INACTIVE);

        assertError(() -> service.create("t-2", "u-1", "c-1", createRequest()), ErrorCode.CONVERSATION_NOT_EXISTED);
        verify(counterRepository, never()).nextNumber(any());
    }

    @Test
    void createAsResolvedClosesConversation() {
        CreateTicketRequest request = createRequest();
        request.setStatus(TicketStatus.RESOLVED);

        service.create("t-1", "u-1", "c-1", request);

        ArgumentCaptor<UpdateConversationStatusRequest> captor = ArgumentCaptor.forClass(UpdateConversationStatusRequest.class);
        verify(conversationService).updateStatus(eq("c-1"), captor.capture());
        assertThat(captor.getValue().getToStatus()).isEqualTo(ConversationStatus.RESOLVED);
        assertThat(captor.getValue().getTrigger()).isEqualTo(StateTrigger.AGENT_RESOLVE);
    }

    @Test
    void automaticCreationLeavesRequiredFieldsEmpty() {
        TicketResponse response = service.createAutomatically(conversation, "tt-refund", "Subject email");

        assertThat(response.getSource()).isEqualTo(TicketSource.EMAIL_AUTO);
        assertThat(response.getStatus()).isEqualTo(TicketStatus.SUBMITTED);
        assertThat(response.getMissingRequiredFields()).containsExactly("f_order");

        when(ticketRepository.findByConversationId("c-1")).thenReturn(Optional.of(new Ticket()));
        assertThat(service.createAutomatically(conversation, "tt-refund", "x")).isNull();
    }

    @Test
    void inboundEmailFollowsChannelConfig() {
        assertThat(service.createFromInboundEmail(conversation, null, "x")).isNull();
        assertThat(service.createFromInboundEmail(conversation, Map.of("convertToTickets", false, "defaultTicketType", "tt-refund"), "x")).isNull();
        assertThat(service.createFromInboundEmail(conversation, Map.of("convertToTickets", true, "defaultTicketType", "Tickets"), "x")).isNull();
        assertThat(service.createFromInboundEmail(conversation, Map.of("convertToTickets", true), "x")).isNull();
        refund.setActive(false);
        assertThat(service.createFromInboundEmail(conversation, Map.of("convertToTickets", true, "defaultTicketType", "tt-refund"), "x")).isNull();
        verify(ticketRepository, never()).save(any());

        refund.setActive(true);
        TicketResponse response = service.createFromInboundEmail(conversation,
                Map.of("convertToTickets", "true", "defaultTicketType", " tt-refund "), "  Hoàn tiền A123 ");
        assertThat(response.getTitle()).isEqualTo("Hoàn tiền A123");
        assertThat(response.getSource()).isEqualTo(TicketSource.EMAIL_AUTO);
        assertThat(response.getStatus()).isEqualTo(TicketStatus.SUBMITTED);
        assertThat(response.getMissingRequiredFields()).containsExactly("f_order");
    }

    @Test
    void automaticTicketWithoutSubjectGetsFallbackTitle() {
        assertThat(service.createAutomatically(conversation, "tt-refund", null).getTitle()).isEqualTo("Ticket mới");
    }

    @Test
    void resolvingTicketClosesConversationAndReopeningReopensIt() {
        Ticket ticket = existing(TicketStatus.IN_PROGRESS);
        UpdateTicketRequest resolve = new UpdateTicketRequest();
        resolve.setStatus(TicketStatus.RESOLVED);

        service.update("t-1", "u-1", "k-1", resolve);
        assertThat(ticket.getResolvedAt()).isEqualTo(NOW);
        verify(conversationService).updateStatus(eq("c-1"),
                argThat(rq -> rq.getToStatus() == ConversationStatus.RESOLVED));

        conversation.setStatus(ConversationStatus.RESOLVED);
        conversation.setAssignedAgentId("agent-1");
        UpdateTicketRequest reopen = new UpdateTicketRequest();
        reopen.setStatus(TicketStatus.WAITING_ON_CUSTOMER);

        service.update("t-1", "u-1", "k-1", reopen);
        assertThat(ticket.getResolvedAt()).isNull();
        verify(conversationService).updateStatus(eq("c-1"),
                argThat(rq -> rq.getToStatus() == ConversationStatus.AGENT_HANDLED));
    }

    @Test
    void updateKeepsUntouchedFieldsAndValidatesValues() {
        Ticket ticket = existing(TicketStatus.SUBMITTED);
        UpdateTicketRequest request = new UpdateTicketRequest();
        request.setPriority(TicketPriority.URGENT);
        request.setDescription("   ");

        TicketResponse response = service.update("t-1", "u-1", "k-1", request);

        assertThat(response.getPriority()).isEqualTo(TicketPriority.URGENT);
        assertThat(ticket.getTitle()).isEqualTo("Hoàn tiền");
        assertThat(ticket.getDescription()).isNull();
        assertThat(ticket.getFieldValues()).containsEntry("f_order", "A123");
        verifyNoInteractions(conversationService);

        ticket.getFieldValues().put("f_removed", "giá trị cũ");
        UpdateTicketRequest values = new UpdateTicketRequest();
        values.setFieldValues(Map.of("f_order", "B456"));
        service.update("t-1", "u-1", "k-1", values);
        assertThat(ticket.getFieldValues()).containsOnly(Map.entry("f_order", "B456"), Map.entry("f_removed", "giá trị cũ"));

        UpdateTicketRequest bad = new UpdateTicketRequest();
        bad.setFieldValues(Map.of("f_order", "A", "f_amount", "nhiều"));
        assertError(() -> service.update("t-1", "u-1", "k-1", bad), ErrorCode.TICKET_FIELD_VALUE_INVALID);
        assertError(() -> service.update("t-2", "u-1", "k-1", request), ErrorCode.TICKET_NOT_FOUND);
    }

    @Test
    void changeTypeCarriesOverMatchingFields() {
        Ticket ticket = existing(TicketStatus.IN_PROGRESS);
        ChangeTicketTypeRequest request = new ChangeTicketTypeRequest();
        request.setTypeId("tt-bug");

        TicketResponse response = service.changeType("t-1", "u-1", "k-1", request);

        assertThat(ticket.getTypeId()).isEqualTo("tt-bug");
        assertThat(ticket.getFieldValues()).containsOnly(Map.entry("f_b_order", "A123"));
        assertThat(response.getTypeName()).isEqualTo("Báo lỗi");
        assertThat(response.getMissingRequiredFields()).containsExactly("f_b_device");

        refund.setActive(false);
        request.setTypeId("tt-refund");
        assertError(() -> service.changeType("t-1", "u-1", "k-1", request), ErrorCode.TICKET_TYPE_INACTIVE);
    }
}
