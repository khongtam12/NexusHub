package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.response.ConversationDetailResponse;
import iuh.fit.conversationservice.dto.response.ConversationListResponse;
import iuh.fit.conversationservice.dto.response.ConversationPageResponse;
import iuh.fit.conversationservice.model.*;
import iuh.fit.conversationservice.repository.TicketRepository;
import iuh.fit.conversationservice.repository.TicketTypeRepository;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TicketSummaryServiceTest {

    private final TicketRepository ticketRepository = mock(TicketRepository.class);
    private final TicketTypeRepository typeRepository = mock(TicketTypeRepository.class);
    private final TicketSummaryService service = new TicketSummaryService(ticketRepository, typeRepository);

    @Test
    void attachesSummaryToPageListAndDetail() {
        Ticket ticket = Ticket.builder().id("k-1").conversation(Conversation.builder().id("c-1").build()).number(1024).type(TicketType.builder().id("tt-1").build()).title("Hoàn tiền")
                .status(TicketStatus.WAITING_ON_CUSTOMER).priority(TicketPriority.HIGH).build();
        when(ticketRepository.findByConversationIdIn(anyCollection())).thenReturn(List.of(ticket));
        when(typeRepository.findAllById(Set.of("tt-1")))
                .thenReturn(List.of(TicketType.builder().id("tt-1").name("Hoàn tiền").icon("💸").build()));

        ConversationListResponse withTicket = ConversationListResponse.builder().id("c-1").build();
        ConversationListResponse without = ConversationListResponse.builder().id("c-2").build();
        service.attach(ConversationPageResponse.builder().conversations(new ArrayList<>(List.of(withTicket, without))).build());

        assertThat(withTicket.getTicket().getNumber()).isEqualTo(1024);
        assertThat(withTicket.getTicket().getStatus()).isEqualTo(TicketStatus.WAITING_ON_CUSTOMER);
        assertThat(withTicket.getTicket().getPriority()).isEqualTo(TicketPriority.HIGH);
        assertThat(withTicket.getTicket().getTypeIcon()).isEqualTo("💸");
        assertThat(without.getTicket()).isNull();

        ConversationListResponse inList = ConversationListResponse.builder().id("c-1").build();
        service.attach(List.of(inList));
        assertThat(inList.getTicket().getId()).isEqualTo("k-1");

        ConversationDetailResponse detail = ConversationDetailResponse.builder().id("c-1").build();
        service.attach(detail);
        assertThat(detail.getTicket().getTypeName()).isEqualTo("Hoàn tiền");

        assertThat(service.attach("khác")).isEqualTo("khác");
    }

    @Test
    void emptyPageDoesNotQuery() {
        service.attach(ConversationPageResponse.builder().conversations(new ArrayList<>()).build());
        verifyNoInteractions(ticketRepository);
    }

    @Test
    void statusFilterParsing() {
        assertThat(TicketSummaryService.parseStatuses(null)).isEqualTo(TicketSummaryService.OPEN_STATUSES);
        assertThat(TicketSummaryService.parseStatuses("open")).isEqualTo(TicketSummaryService.OPEN_STATUSES);
        assertThat(TicketSummaryService.parseStatuses("ALL")).containsExactly(TicketStatus.values());
        assertThat(TicketSummaryService.parseStatuses("resolved")).containsExactly(TicketStatus.RESOLVED);
        assertThat(TicketSummaryService.parseStatuses("lạ")).isEqualTo(TicketSummaryService.OPEN_STATUSES);
    }

    @Test
    void countUsesOpenStatusesAndIgnoresMissingTenant() {
        when(ticketRepository.countVisible("t-1", TicketSummaryService.OPEN_STATUSES, true, "m-1")).thenReturn(7L);
        when(ticketRepository.countVisible("t-1", TicketSummaryService.OPEN_STATUSES, false, null)).thenReturn(12L);
        assertThat(service.countOpen("t-1", new InboxAccessService.Requester("m-1", false))).isEqualTo(7);
        assertThat(service.countOpen("t-1", new InboxAccessService.Requester(null, true))).isEqualTo(12);
        assertThat(service.countOpen(null, new InboxAccessService.Requester("m-1", false))).isZero();
    }
}
