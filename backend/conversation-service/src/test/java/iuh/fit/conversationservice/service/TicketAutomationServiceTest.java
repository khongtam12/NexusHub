package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.model.*;
import iuh.fit.conversationservice.repository.TicketRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class TicketAutomationServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-02T03:00:00Z");

    private final TicketRepository ticketRepository = mock(TicketRepository.class);
    private final TicketPresenter presenter = mock(TicketPresenter.class);
    private final TicketAutomationService service =
            new TicketAutomationService(ticketRepository, presenter, Clock.fixed(NOW, ZoneOffset.UTC));

    private Conversation conversation;
    private Ticket ticket;

    @BeforeEach
    void setUp() {
        conversation = Conversation.builder().id("c1").tenantId("t1").status(ConversationStatus.PENDING_AGENT).build();
        ticket = Ticket.builder().id("k1").conversation(Conversation.builder().id("c1").build()).tenantId("t1").number(7).status(TicketStatus.SUBMITTED).build();
        when(ticketRepository.findByConversationId("c1")).thenReturn(Optional.of(ticket));
    }

    private void transition(ConversationStatus from, ConversationStatus to) {
        transition(from, to, conversation.getAssignedAgentId());
    }

    private void transition(ConversationStatus from, ConversationStatus to, String fromAssignee) {
        conversation.setStatus(to);
        service.onTransition(conversation, from, fromAssignee);
    }

    @Test
    void conversationResolvedFromAnywhereResolvesTicket() {
        transition(ConversationStatus.AGENT_HANDLED, ConversationStatus.RESOLVED);

        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.RESOLVED);
        assertThat(ticket.getResolvedAt()).isEqualTo(NOW);
        verify(presenter).publish(ticket);
    }

    @Test
    void reopenedConversationMovesResolvedTicketToInProgress() {
        ticket.setStatus(TicketStatus.RESOLVED);
        ticket.setResolvedAt(NOW.minusSeconds(60));

        transition(ConversationStatus.RESOLVED, ConversationStatus.PENDING_AGENT);

        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
        assertThat(ticket.getResolvedAt()).isNull();
    }

    @Test
    void assigningSubmittedTicketMovesItToInProgress() {
        conversation.setAssignedAgentId("agent-1");

        transition(ConversationStatus.PENDING_AGENT, ConversationStatus.AGENT_HANDLED, null);

        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
    }

    @Test
    void reassigningToAnotherAgentStartsSubmittedTicket() {
        conversation.setAssignedAgentId("agent-2");

        transition(ConversationStatus.AGENT_HANDLED, ConversationStatus.AGENT_HANDLED, "agent-1");

        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
    }

    @Test
    void submittedTicketChosenByAgentIsKeptWhenAssigneeDoesNotChange() {
        conversation.setAssignedAgentId("agent-1");

        transition(ConversationStatus.RESOLVED, ConversationStatus.AGENT_HANDLED, "agent-1");

        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.SUBMITTED);
        verify(ticketRepository, never()).save(any());
    }

    @Test
    void waitingTicketIsNotTouchedByAssignmentChanges() {
        ticket.setStatus(TicketStatus.WAITING_ON_CUSTOMER);
        conversation.setAssignedAgentId("agent-1");

        transition(ConversationStatus.PENDING_AGENT, ConversationStatus.AGENT_HANDLED, null);

        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.WAITING_ON_CUSTOMER);
        verifyNoInteractions(presenter);
    }

    @Test
    void ticketReturnsToSubmittedWhenConversationLosesItsAssignee() {
        ticket.setStatus(TicketStatus.IN_PROGRESS);
        conversation.setAssignedAgentId(null);

        transition(ConversationStatus.AGENT_HANDLED, ConversationStatus.PENDING_AGENT, "agent-1");

        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.SUBMITTED);
        verify(presenter).publish(ticket);
    }

    @Test
    void ticketStaysInProgressWhenAssigneeIsKeptOnInboxChange() {
        ticket.setStatus(TicketStatus.IN_PROGRESS);
        conversation.setAssignedAgentId("agent-1");

        transition(ConversationStatus.AGENT_HANDLED, ConversationStatus.AGENT_HANDLED, "agent-1");

        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
        verify(ticketRepository, never()).save(any());
    }

    @Test
    void waitingTicketIsKeptWhenConversationLosesItsAssignee() {
        ticket.setStatus(TicketStatus.WAITING_ON_CUSTOMER);
        conversation.setAssignedAgentId(null);

        transition(ConversationStatus.AGENT_HANDLED, ConversationStatus.PENDING_AGENT, "agent-1");

        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.WAITING_ON_CUSTOMER);
    }

    @Test
    void alreadyResolvedTicketIsNotRepublished() {
        ticket.setStatus(TicketStatus.RESOLVED);

        transition(ConversationStatus.AGENT_HANDLED, ConversationStatus.RESOLVED);

        verify(ticketRepository, never()).save(any());
        verifyNoInteractions(presenter);
    }

    @Test
    void agentReplyStartsSubmittedTicketButBotsDoNot() {
        service.onMessage(conversation, "AGENT", "system:auto-reply");
        service.onMessage(conversation, "BOT", "bot");
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.SUBMITTED);

        service.onMessage(conversation, "AGENT", "agent-1");
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
    }

    @Test
    void customerReplyWhileWaitingMovesBackToInProgress() {
        ticket.setStatus(TicketStatus.WAITING_ON_CUSTOMER);
        service.onMessage(conversation, "CUSTOMER", "contact-1");
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);

        service.onMessage(conversation, "CUSTOMER", "contact-1");
        verify(presenter, times(1)).publish(ticket);
    }

    @Test
    void conversationWithoutTicketIsIgnored() {
        when(ticketRepository.findByConversationId("c2")).thenReturn(Optional.empty());
        Conversation other = Conversation.builder().id("c2").status(ConversationStatus.RESOLVED).build();

        service.onTransition(other, ConversationStatus.AGENT_HANDLED, null);
        service.onMessage(other, "AGENT", "agent-1");

        verify(ticketRepository, never()).save(any());
    }
}
