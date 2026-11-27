package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.response.ConversationDetailResponse;
import iuh.fit.conversationservice.dto.response.ConversationListResponse;
import iuh.fit.conversationservice.dto.response.ConversationPageResponse;
import iuh.fit.conversationservice.model.ConversationSla;
import iuh.fit.conversationservice.model.ConversationSlaTarget;
import iuh.fit.conversationservice.model.SlaMetric;
import iuh.fit.conversationservice.model.SlaTargetStatus;
import iuh.fit.conversationservice.repository.ConversationSlaTargetRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SlaSummaryServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-02T03:00:00Z");

    private final ConversationSlaTargetRepository targetRepository = mock(ConversationSlaTargetRepository.class);
    private final SlaSummaryService service = new SlaSummaryService(targetRepository, Clock.fixed(NOW, ZoneOffset.UTC));

    private static ConversationSlaTarget target(String conversationId, SlaMetric metric, SlaTargetStatus status, long dueOffsetSeconds) {
        Instant due = NOW.plusSeconds(dueOffsetSeconds);
        return ConversationSlaTarget.builder().sla(ConversationSla.builder().conversationId(conversationId).build()).metric(metric).status(status)
                .startedAt(due.minusSeconds(3600)).warnAt(due.minusSeconds(720)).dueAt(due).build();
    }

    private static ConversationListResponse item(String id) {
        return ConversationListResponse.builder().id(id).build();
    }

    @Test
    void picksBreachedTargetFirstThenEarliestDue() {
        when(targetRepository.findOpenByConversationIds(any())).thenReturn(List.of(
                target("c1", SlaMetric.FIRST_RESPONSE, SlaTargetStatus.ACTIVE, 60),
                target("c1", SlaMetric.RESOLUTION, SlaTargetStatus.BREACHED, -10),
                target("c2", SlaMetric.RESOLUTION, SlaTargetStatus.ACTIVE, 3600),
                target("c2", SlaMetric.NEXT_RESPONSE, SlaTargetStatus.ACTIVE, 120)));

        var summaries = service.summarize(List.of("c1", "c2", "c3"));

        assertThat(summaries.get("c1").getMetric()).isEqualTo(SlaMetric.RESOLUTION);
        assertThat(summaries.get("c1").getStatus()).isEqualTo(SlaTargetStatus.BREACHED);
        assertThat(summaries.get("c2").getMetric()).isEqualTo(SlaMetric.NEXT_RESPONSE);
        assertThat(summaries).doesNotContainKey("c3");
    }

    @Test
    void attachesToPageListAndDetailWithOneQueryPerCall() {
        when(targetRepository.findOpenByConversationIds(any())).thenReturn(List.of(
                target("c1", SlaMetric.FIRST_RESPONSE, SlaTargetStatus.ACTIVE, 60)));

        ConversationPageResponse page = ConversationPageResponse.builder()
                .conversations(new ArrayList<>(List.of(item("c1"), item("c2")))).build();
        service.attach(page);
        assertThat(page.getConversations().get(0).getSla().getMetric()).isEqualTo(SlaMetric.FIRST_RESPONSE);
        assertThat(page.getConversations().get(1).getSla()).isNull();

        List<ConversationListResponse> list = List.of(item("c1"));
        service.attach(list);
        assertThat(list.get(0).getSla()).isNotNull();

        ConversationDetailResponse detail = ConversationDetailResponse.builder().id("c1").build();
        service.attach(detail);
        assertThat(detail.getSla().getDueAt()).isEqualTo(NOW.plusSeconds(60));

        verify(targetRepository, times(3)).findOpenByConversationIds(any());
        assertThat(service.attach("other")).isEqualTo("other");
    }

    @Test
    void emptyPageSkipsQuery() {
        service.attach(ConversationPageResponse.builder().conversations(new ArrayList<>()).build());
        verify(targetRepository, never()).findOpenByConversationIds(any());
    }

    @Test
    void countsWarningForTenantAndZeroWithoutTenant() {
        when(targetRepository.findWarningConversationIds(eq("t-1"), eq(NOW), any()))
                .thenReturn(new PageImpl<>(List.of("c1"), PageRequest.of(0, 1), 7));

        assertThat(service.countWarning("t-1")).isEqualTo(7);
        assertThat(service.countWarning(null)).isZero();
        assertThat(service.countWarning(" ")).isZero();
    }

    @Test
    void clampsWarningPageSize() {
        when(targetRepository.findWarningConversationIds(any(), any(), any())).thenReturn(new PageImpl<>(List.of()));

        service.warningConversationIds("t-1", -3, 1000);

        verify(targetRepository).findWarningConversationIds("t-1", NOW, PageRequest.of(0, 100));
    }
}
