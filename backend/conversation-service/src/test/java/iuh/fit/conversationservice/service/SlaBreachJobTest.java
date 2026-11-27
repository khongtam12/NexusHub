package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.mapper.SlaMapper;
import iuh.fit.conversationservice.model.ConversationSla;
import iuh.fit.conversationservice.model.ConversationSlaTarget;
import iuh.fit.conversationservice.model.SlaMetric;
import iuh.fit.conversationservice.model.SlaTargetStatus;
import iuh.fit.conversationservice.repository.ConversationSlaRepository;
import iuh.fit.conversationservice.repository.ConversationSlaTargetRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SlaBreachJobTest {

    private static final Instant NOW = Instant.parse("2026-11-02T03:00:00Z");

    private final ConversationSlaTargetRepository targetRepository = mock(ConversationSlaTargetRepository.class);
    private final ConversationSlaRepository slaRepository = mock(ConversationSlaRepository.class);
    private final SlaRealtimePublisher publisher = mock(SlaRealtimePublisher.class);
    private final SlaBreachJob job = new SlaBreachJob(targetRepository, slaRepository, publisher, new SlaMapper(),
            Clock.fixed(NOW, ZoneOffset.UTC));

    private static ConversationSlaTarget target(String id, String conversationId) {
        return ConversationSlaTarget.builder().id(id).tenantId("tenant-1").sla(ConversationSla.builder().conversationId(conversationId).build())
                .metric(SlaMetric.FIRST_RESPONSE).targetMinutes(60).startedAt(NOW.minusSeconds(7200))
                .warnAt(NOW.minusSeconds(4320)).dueAt(NOW.minusSeconds(3600)).status(SlaTargetStatus.ACTIVE).build();
    }

    @Test
    void marksOverdueTargetsBreachedAndPublishesOncePerConversation() {
        ConversationSlaTarget a1 = target("a1", "conv-a");
        ConversationSlaTarget a2 = target("a2", "conv-a");
        ConversationSlaTarget b1 = target("b1", "conv-b");
        when(targetRepository.findTop500ByStatusAndDueAtLessThanEqualOrderByDueAtAsc(SlaTargetStatus.ACTIVE, NOW))
                .thenReturn(List.of(a1, a2, b1));
        when(slaRepository.findById(anyString())).thenAnswer(inv -> Optional.of(
                ConversationSla.builder().conversationId(inv.getArgument(0)).tenantId("tenant-1").attachedAt(NOW).build()));
        when(targetRepository.findByConversationIdOrderByStartedAtAsc(anyString())).thenReturn(List.of());

        job.markBreached();

        assertThat(List.of(a1, a2, b1)).allMatch(t -> t.getStatus() == SlaTargetStatus.BREACHED);
        assertThat(List.of(a1, a2, b1)).allMatch(t -> t.getCompletedAt() == null);
        verify(publisher).publish(eq("tenant-1"), eq("conv-a"), any());
        verify(publisher).publish(eq("tenant-1"), eq("conv-b"), any());
        verifyNoMoreInteractions(publisher);
    }

    @Test
    void nothingToDoWhenNoOverdueTargets() {
        when(targetRepository.findTop500ByStatusAndDueAtLessThanEqualOrderByDueAtAsc(SlaTargetStatus.ACTIVE, NOW))
                .thenReturn(List.of());

        job.markBreached();

        verifyNoInteractions(publisher);
        verify(targetRepository, never()).save(any());
    }
}
