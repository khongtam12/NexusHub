package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.response.ConversationSlaResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.mapper.SlaMapper;
import iuh.fit.conversationservice.model.*;
import iuh.fit.conversationservice.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Kiểm tra luật chạy/dừng đồng hồ SLA (docs/slas-plan.md mục 3.2) với repository giả lập trong bộ nhớ.
 */
class SlaClockServiceTest {

    private static final String TENANT = "tenant-1";
    private static final String CONV = "conv-1";
    private static final Instant T0 = Instant.parse("2026-11-02T03:00:00Z"); // 10:00 thứ Hai giờ VN

    private final MutableClock clock = new MutableClock(T0);
    private final Map<String, ConversationSla> slas = new HashMap<>();
    private final List<ConversationSlaTarget> targets = new ArrayList<>();
    private final List<SlaPolicy> policies = new ArrayList<>();

    private ConversationSlaRepository slaRepository;
    private ConversationSlaTargetRepository targetRepository;
    private SlaPolicyRepository policyRepository;
    private ConversationMetricsRepository metricsRepository;
    private ConversationRepository conversationRepository;
    private SlaRealtimePublisher publisher;
    private SlaClockService service;

    private Conversation conversation;
    private TeamInbox inbox;

    @BeforeEach
    void setUp() {
        slaRepository = mock(ConversationSlaRepository.class);
        when(slaRepository.findById(anyString())).thenAnswer(inv -> Optional.ofNullable(slas.get(inv.<String>getArgument(0))));
        when(slaRepository.save(any())).thenAnswer(inv -> {
            ConversationSla sla = inv.getArgument(0);
            if (sla.getConversationId() == null) sla.setConversationId(sla.getConversation().getId());
            slas.put(sla.getConversationId(), sla);
            return sla;
        });

        targetRepository = mock(ConversationSlaTargetRepository.class);
        when(targetRepository.findByConversationIdOrderByStartedAtAsc(anyString())).thenAnswer(inv -> targets.stream()
                .filter(t -> t.getConversationId().equals(inv.getArgument(0)))
                .sorted(Comparator.comparing(ConversationSlaTarget::getStartedAt))
                .toList());
        when(targetRepository.save(any())).thenAnswer(inv -> {
            ConversationSlaTarget target = inv.getArgument(0);
            if (target.getId() == null) {
                target.setId(UUID.randomUUID().toString());
                targets.add(target);
            }
            return target;
        });

        policyRepository = mock(SlaPolicyRepository.class);
        when(policyRepository.findActiveForInbox(eq(TENANT), anyString())).thenAnswer(inv -> policies.stream()
                .filter(p -> p.isActive() && p.getInboxIds().contains(inv.<String>getArgument(1)))
                .toList());
        when(policyRepository.findFirstByTenantIdAndDefaultPolicyTrueAndActiveTrue(TENANT)).thenAnswer(inv -> policies.stream()
                .filter(p -> p.isActive() && p.isDefaultPolicy())
                .findFirst());

        metricsRepository = mock(ConversationMetricsRepository.class);
        when(metricsRepository.findById(anyString())).thenReturn(Optional.empty());

        inbox = new TeamInbox("inbox-1");
        inbox.setTenantId(TENANT);
        conversation = Conversation.builder().id(CONV).tenantId(TENANT).inbox(inbox).status(ConversationStatus.BOT_HANDLED).build();
        conversationRepository = mock(ConversationRepository.class);
        when(conversationRepository.findById(CONV)).thenReturn(Optional.of(conversation));

        publisher = mock(SlaRealtimePublisher.class);
        service = new SlaClockService(slaRepository, targetRepository, policyRepository, metricsRepository,
                conversationRepository, new BusinessHoursCalculator(new OfficeHoursEvaluator()), publisher,
                new SlaMapper(), clock);
    }

    // ------------------------------------------------------------------ helpers

    private SlaPolicy policy(String id, Integer frt, Integer nrt, Integer ttr, boolean isDefault, String... inboxIds) {
        SlaPolicy policy = SlaPolicy.builder().id(id).tenantId(TENANT).name("Policy " + id)
                .firstResponseMinutes(frt).nextResponseMinutes(nrt).resolutionMinutes(ttr)
                .defaultPolicy(isDefault).active(true)
                .inboxes(new LinkedHashSet<>(List.of(inboxIds).stream().map(TeamInbox::new).toList())).build();
        policies.add(policy);
        return policy;
    }

    /** Đổi trạng thái hội thoại rồi gọi hook như ConversationTransitionRecorder. */
    private void transition(ConversationStatus to) {
        ConversationStatus from = conversation.getStatus();
        conversation.setStatus(to);
        service.onTransition(conversation, from);
    }

    private void agentReply() {
        service.onMessage(conversation, "AGENT", "agent-1", clock.instant());
    }

    private void customerMessage() {
        service.onMessage(conversation, "CUSTOMER", "contact-1", clock.instant());
    }

    private List<ConversationSlaTarget> targetsOf(SlaMetric metric) {
        return targets.stream().filter(t -> t.getMetric() == metric).toList();
    }

    private ConversationSlaTarget only(SlaMetric metric) {
        List<ConversationSlaTarget> list = targetsOf(metric);
        assertThat(list).hasSize(1);
        return list.get(0);
    }

    // ------------------------------------------------------------------ tests

    @Nested
    class Attach {

        @Test
        void firstHandoffAttachesInboxPolicyAndStartsFrtAndTtr() {
            policy("p-inbox", 60, 30, 480, false, "inbox-1");
            policy("p-default", 10, 10, 10, true);

            transition(ConversationStatus.PENDING_AGENT);

            ConversationSla sla = slas.get(CONV);
            assertThat(sla.getPolicyId()).isEqualTo("p-inbox");
            assertThat(sla.getPolicyName()).isEqualTo("Policy p-inbox");
            ConversationSlaTarget frt = only(SlaMetric.FIRST_RESPONSE);
            assertThat(frt.getStatus()).isEqualTo(SlaTargetStatus.ACTIVE);
            assertThat(frt.getStartedAt()).isEqualTo(T0);
            assertThat(frt.getDueAt()).isEqualTo(T0.plus(Duration.ofMinutes(60)));
            assertThat(frt.getWarnAt()).isEqualTo(T0.plus(Duration.ofMinutes(48)));
            assertThat(only(SlaMetric.RESOLUTION).getDueAt()).isEqualTo(T0.plus(Duration.ofMinutes(480)));
            assertThat(targetsOf(SlaMetric.NEXT_RESPONSE)).isEmpty();
            verify(publisher).publish(eq(TENANT), eq(CONV), any());
        }

        @Test
        void fallsBackToDefaultPolicy() {
            policy("p-other", 60, null, null, false, "inbox-2");
            policy("p-default", 15, null, null, true);

            transition(ConversationStatus.PENDING_AGENT);

            assertThat(slas.get(CONV).getPolicyId()).isEqualTo("p-default");
            assertThat(only(SlaMetric.FIRST_RESPONSE).getTargetMinutes()).isEqualTo(15);
            assertThat(targetsOf(SlaMetric.RESOLUTION)).isEmpty();
        }

        @Test
        void inactivePoliciesAreIgnored() {
            policy("p-inbox", 60, null, null, false, "inbox-1").setActive(false);
            policy("p-default", 60, null, null, true).setActive(false);

            transition(ConversationStatus.PENDING_AGENT);

            assertThat(slas).isEmpty();
            assertThat(targets).isEmpty();
        }

        @Test
        void noPolicyMeansNoSla() {
            transition(ConversationStatus.PENDING_AGENT);

            assertThat(slas).isEmpty();
            verifyNoInteractions(publisher);
        }

        @Test
        void botHandledDoesNotAttach() {
            policy("p-default", 60, null, null, true);
            conversation.setStatus(null);

            transition(ConversationStatus.BOT_HANDLED);

            assertThat(slas).isEmpty();
        }

        @Test
        void conversationCreatedNeedingHumanAttachesImmediately() {
            policy("p-default", 60, null, null, true);
            conversation.setStatus(null);

            transition(ConversationStatus.PENDING_AGENT);

            assertThat(only(SlaMetric.FIRST_RESPONSE).getStartedAt()).isEqualTo(T0);
        }

        @Test
        void attachesOnlyOnce() {
            policy("p-default", 60, null, 120, true);
            transition(ConversationStatus.PENDING_AGENT);
            clock.advanceMinutes(5);

            transition(ConversationStatus.AGENT_HANDLED);
            transition(ConversationStatus.PENDING_AGENT);

            assertThat(targetsOf(SlaMetric.FIRST_RESPONSE)).hasSize(1);
            assertThat(targetsOf(SlaMetric.RESOLUTION)).hasSize(1);
        }

        @Test
        void policyIsSnapshotted() {
            SlaPolicy policy = policy("p-default", 60, 30, null, true);
            transition(ConversationStatus.PENDING_AGENT);

            policy.setNextResponseMinutes(5);
            agentReply();
            customerMessage();

            assertThat(only(SlaMetric.NEXT_RESPONSE).getTargetMinutes()).isEqualTo(30);
        }

        @Test
        void businessHoursPolicyUsesInboxOfficeHours() {
            inbox.setOfficeHoursEnabled(true);
            inbox.setWorkingDays("MON,TUE,WED,THU,FRI");
            inbox.setStartTime("09:00");
            inbox.setEndTime("17:00");
            inbox.setTimezone("Asia/Ho_Chi_Minh");
            policy("p-default", 8 * 60, null, null, true).setBusinessHoursOnly(true);

            transition(ConversationStatus.PENDING_AGENT); // 10:00 thứ Hai

            ConversationSlaTarget frt = only(SlaMetric.FIRST_RESPONSE);
            assertThat(frt.isBusinessHoursOnly()).isTrue();
            assertThat(frt.getDueAt()).isEqualTo(Instant.parse("2026-11-03T03:00:00Z")); // 10:00 thứ Ba
            assertThat(frt.getWarnAt()).isEqualTo(Instant.parse("2026-11-02T09:24:00Z")); // 16:24 thứ Hai
        }
    }

    @Nested
    class Responses {

        @BeforeEach
        void attach() {
            policy("p", 60, 30, 480, true);
            transition(ConversationStatus.PENDING_AGENT);
        }

        @Test
        void agentReplyBeforeDueMeetsFrt() {
            clock.advanceMinutes(20);
            agentReply();

            ConversationSlaTarget frt = only(SlaMetric.FIRST_RESPONSE);
            assertThat(frt.getStatus()).isEqualTo(SlaTargetStatus.MET);
            assertThat(frt.getCompletedAt()).isEqualTo(T0.plus(Duration.ofMinutes(20)));
            assertThat(only(SlaMetric.RESOLUTION).getStatus()).isEqualTo(SlaTargetStatus.ACTIVE);
        }

        @Test
        void agentReplyAfterDueIsBreachedEvenBeforeJobRuns() {
            clock.advanceMinutes(75);
            agentReply();

            ConversationSlaTarget frt = only(SlaMetric.FIRST_RESPONSE);
            assertThat(frt.getStatus()).isEqualTo(SlaTargetStatus.BREACHED);
            assertThat(frt.getCompletedAt()).isEqualTo(T0.plus(Duration.ofMinutes(75)));
        }

        @Test
        void replyToAlreadyBreachedTargetRecordsCompletion() {
            only(SlaMetric.FIRST_RESPONSE).setStatus(SlaTargetStatus.BREACHED); // job đã đánh dấu
            clock.advanceMinutes(90);
            agentReply();

            ConversationSlaTarget frt = only(SlaMetric.FIRST_RESPONSE);
            assertThat(frt.getStatus()).isEqualTo(SlaTargetStatus.BREACHED);
            assertThat(frt.getCompletedAt()).isEqualTo(T0.plus(Duration.ofMinutes(90)));
        }

        @Test
        void botAndSystemMessagesDoNotCount() {
            service.onMessage(conversation, "AGENT", "system:auto-reply", clock.instant());
            service.onMessage(conversation, "BOT", "bot", clock.instant());

            assertThat(only(SlaMetric.FIRST_RESPONSE).getStatus()).isEqualTo(SlaTargetStatus.ACTIVE);
        }

        @Test
        void customerMessageBeforeAnyAgentReplyDoesNotStartNrt() {
            customerMessage();

            assertThat(targetsOf(SlaMetric.NEXT_RESPONSE)).isEmpty();
        }

        @Test
        void customerMessageAfterAgentReplyStartsNrtOnce() {
            clock.advanceMinutes(10);
            agentReply();
            clock.advanceMinutes(5);
            customerMessage();
            clock.advanceMinutes(1);
            customerMessage(); // NRT đang mở: không tạo thêm

            ConversationSlaTarget nrt = only(SlaMetric.NEXT_RESPONSE);
            assertThat(nrt.getStartedAt()).isEqualTo(T0.plus(Duration.ofMinutes(15)));
            assertThat(nrt.getDueAt()).isEqualTo(T0.plus(Duration.ofMinutes(45)));

            clock.advanceMinutes(4);
            agentReply();
            assertThat(nrt.getStatus()).isEqualTo(SlaTargetStatus.MET);

            clock.advanceMinutes(2);
            customerMessage(); // vòng mới
            assertThat(targetsOf(SlaMetric.NEXT_RESPONSE)).hasSize(2);
        }

        @Test
        void nrtStartsWhenPolicyHasNoFrtButAgentAlreadyReplied() {
            slas.get(CONV).setFirstResponseMinutes(null);
            targets.removeIf(t -> t.getMetric() == SlaMetric.FIRST_RESPONSE);
            ConversationMetrics metrics = new ConversationMetrics();
            metrics.setFirstAgentReplyAt(LocalDateTime.now());
            when(metricsRepository.findById(CONV)).thenReturn(Optional.of(metrics));

            customerMessage();

            assertThat(targetsOf(SlaMetric.NEXT_RESPONSE)).hasSize(1);
        }
    }

    @Nested
    class ResolveAndReopen {

        @BeforeEach
        void attach() {
            policy("p", 60, 30, 480, true);
            transition(ConversationStatus.PENDING_AGENT);
        }

        @Test
        void resolveMeetsTtrAndCancelsOpenResponses() {
            clock.advanceMinutes(30);
            transition(ConversationStatus.RESOLVED);

            assertThat(only(SlaMetric.RESOLUTION).getStatus()).isEqualTo(SlaTargetStatus.MET);
            ConversationSlaTarget frt = only(SlaMetric.FIRST_RESPONSE);
            assertThat(frt.getStatus()).isEqualTo(SlaTargetStatus.CANCELLED);
            assertThat(frt.getCompletedAt()).isEqualTo(T0.plus(Duration.ofMinutes(30)));
        }

        @Test
        void resolveKeepsBreachedStatusButRecordsCompletion() {
            only(SlaMetric.RESOLUTION).setStatus(SlaTargetStatus.BREACHED);
            clock.advanceMinutes(600);
            transition(ConversationStatus.RESOLVED);

            ConversationSlaTarget ttr = only(SlaMetric.RESOLUTION);
            assertThat(ttr.getStatus()).isEqualTo(SlaTargetStatus.BREACHED);
            assertThat(ttr.getCompletedAt()).isEqualTo(T0.plus(Duration.ofMinutes(600)));
        }

        @Test
        void customerMessageOnResolvedConversationDoesNotStartNrt() {
            agentReply();
            transition(ConversationStatus.RESOLVED);

            customerMessage();

            assertThat(targetsOf(SlaMetric.NEXT_RESPONSE)).isEmpty();
        }

        @Test
        void reopenStartsNewTtrOnly() {
            agentReply();
            transition(ConversationStatus.RESOLVED);
            clock.advanceMinutes(60);

            transition(ConversationStatus.PENDING_AGENT);

            assertThat(targetsOf(SlaMetric.RESOLUTION)).hasSize(2);
            ConversationSlaTarget newTtr = targetsOf(SlaMetric.RESOLUTION).get(1);
            assertThat(newTtr.getStatus()).isEqualTo(SlaTargetStatus.ACTIVE);
            assertThat(newTtr.getStartedAt()).isEqualTo(T0.plus(Duration.ofMinutes(60)));
            assertThat(targetsOf(SlaMetric.FIRST_RESPONSE)).hasSize(1);
        }

        @Test
        void reopenViaBotThenHandoffStartsTtrAtHandoff() {
            transition(ConversationStatus.RESOLVED);
            transition(ConversationStatus.BOT_HANDLED);
            assertThat(targetsOf(SlaMetric.RESOLUTION)).hasSize(1);

            clock.advanceMinutes(15);
            transition(ConversationStatus.PENDING_AGENT);

            assertThat(targetsOf(SlaMetric.RESOLUTION)).hasSize(2);
            assertThat(targetsOf(SlaMetric.RESOLUTION).get(1).getStartedAt()).isEqualTo(T0.plus(Duration.ofMinutes(15)));
        }

        @Test
        void sameStatusTransitionIsIgnored() {
            // Ví dụ chuyển team inbox hoặc đổi assignee: trạng thái không đổi thì SLA giữ nguyên.
            service.onTransition(conversation, ConversationStatus.PENDING_AGENT);

            assertThat(targets).hasSize(2);
            verify(publisher, times(1)).publish(any(), any(), any());
        }
    }

    @Nested
    class Remove {

        @Test
        void removeCancelsActiveTargetsAndStopsFutureTargets() {
            policy("p", 60, 30, 480, true);
            transition(ConversationStatus.PENDING_AGENT);
            only(SlaMetric.RESOLUTION).setStatus(SlaTargetStatus.BREACHED);
            clock.advanceMinutes(5);

            ConversationSlaResponse response = service.remove(TENANT, CONV, "manager-1");

            assertThat(response.isRemoved()).isTrue();
            assertThat(slas.get(CONV).getRemovedBy()).isEqualTo("manager-1");
            assertThat(only(SlaMetric.FIRST_RESPONSE).getStatus()).isEqualTo(SlaTargetStatus.CANCELLED);
            assertThat(only(SlaMetric.RESOLUTION).getStatus()).isEqualTo(SlaTargetStatus.BREACHED);
            assertThat(only(SlaMetric.RESOLUTION).getCompletedAt()).isEqualTo(T0.plus(Duration.ofMinutes(5)));

            agentReply();
            customerMessage();
            transition(ConversationStatus.RESOLVED);
            transition(ConversationStatus.PENDING_AGENT);
            assertThat(targets).hasSize(2);
        }

        @Test
        void removeWithoutSlaIsNotFound() {
            assertThatThrownBy(() -> service.remove(TENANT, CONV, "manager-1"))
                    .isInstanceOf(AppException.class)
                    .extracting(e -> ((AppException) e).getErrorCode())
                    .isEqualTo(ErrorCode.CONVERSATION_SLA_NOT_FOUND);
        }

        @Test
        void otherTenantCannotReadOrRemove() {
            policy("p", 60, null, null, true);
            transition(ConversationStatus.PENDING_AGENT);

            assertThatThrownBy(() -> service.get("tenant-2", CONV)).isInstanceOf(AppException.class);
            assertThatThrownBy(() -> service.remove("tenant-2", CONV, "x")).isInstanceOf(AppException.class);
            assertThat(slas.get(CONV).isRemoved()).isFalse();
        }

        @Test
        void getReturnsNullWithoutSla() {
            assertThat(service.get(TENANT, CONV)).isNull();
        }
    }

    /** Đồng hồ có thể tua để test. */
    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advanceMinutes(long minutes) {
            now = now.plus(Duration.ofMinutes(minutes));
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
