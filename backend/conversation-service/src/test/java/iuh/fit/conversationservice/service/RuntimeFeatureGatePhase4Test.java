package iuh.fit.conversationservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.conversationservice.client.WorkspaceEntitlementsClient;
import iuh.fit.conversationservice.dto.response.ApiResponse;
import iuh.fit.conversationservice.dto.response.WorkspaceEntitlementsResponse;
import iuh.fit.conversationservice.mapper.SlaMapper;
import iuh.fit.conversationservice.model.*;
import iuh.fit.conversationservice.outbound.model.CampaignStatus;
import iuh.fit.conversationservice.outbound.model.OutboundCampaign;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRecipientRepository;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRepository;
import iuh.fit.conversationservice.outbound.service.CampaignAudienceResolver;
import iuh.fit.conversationservice.outbound.service.CampaignSenderValidator;
import iuh.fit.conversationservice.outbound.service.OutboundCampaignRunner;
import iuh.fit.conversationservice.repository.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.Message;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RuntimeFeatureGatePhase4Test {
    private static final String TENANT_ID = "tenant-phase4";
    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-12T22:00:00Z"), ZoneOffset.UTC);

    @Mock WorkspaceEntitlementsClient workspaceClient;
    @Mock ConversationSlaRepository slaRepository;
    @Mock ConversationSlaTargetRepository targetRepository;
    @Mock SlaPolicyRepository policyRepository;
    @Mock ConversationMetricsRepository metricsRepository;
    @Mock ConversationRepository conversationRepository;
    @Mock SlaRealtimePublisher realtimePublisher;
    @Mock OutboundCampaignRepository campaignRepository;
    @Mock OutboundCampaignRecipientRepository recipientRepository;
    @Mock CampaignAudienceResolver audienceResolver;
    @Mock CampaignSenderValidator senderValidator;
    @Mock PlatformTransactionManager transactionManager;

    @Test
    void hasFeatureAndAssignmentMethodRespectPlanAndFailClosedWhenExpiredOrUnavailable() {
        PlanEntitlementGuard guard = new PlanEntitlementGuard(workspaceClient);
        when(workspaceClient.getEntitlements(TENANT_ID)).thenReturn(ApiResponse.success(
                new WorkspaceEntitlementsResponse(
                        "ESSENTIAL", 1, "ACTIVE", "FULL",
                        Map.of(
                                "ROUND_ROBIN_ASSIGNMENT", false,
                                "BALANCED_ASSIGNMENT", false,
                                "SKILL_BASED_ROUTING", false,
                                "OFFICE_HOURS", false,
                                "SLA_POLICIES", false,
                                "OUTBOUND", false),
                        Map.of())));

        assertThat(guard.hasAssignmentMethodFeature(TENANT_ID, AssignmentMethod.MANUAL)).isTrue();
        assertThat(guard.hasAssignmentMethodFeature(TENANT_ID, AssignmentMethod.ROUND_ROBIN)).isFalse();
        assertThat(guard.hasAssignmentMethodFeature(TENANT_ID, AssignmentMethod.BALANCED)).isFalse();
        assertThat(guard.hasAssignmentMethodFeature(TENANT_ID, AssignmentMethod.SKILL_BASED)).isFalse();
        assertThat(guard.hasFeature(TENANT_ID, "OFFICE_HOURS")).isFalse();
        assertThat(guard.hasFeature(TENANT_ID, "SLA_POLICIES")).isFalse();
        assertThat(guard.hasFeature(TENANT_ID, "OUTBOUND")).isFalse();

        // Expired workspace fails closed even if feature map had true
        guard.invalidate(TENANT_ID);
        when(workspaceClient.getEntitlements(TENANT_ID)).thenReturn(ApiResponse.success(
                new WorkspaceEntitlementsResponse(
                        "EXPERT", 1, "EXPIRED", "EXPIRED_RECOVERY",
                        Map.of("SLA_POLICIES", true), Map.of())));
        assertThat(guard.hasFeature(TENANT_ID, "SLA_POLICIES")).isFalse();

        // Workspace-service outage returns UNAVAILABLE (distinct from DENIED) and hasFeature fails closed
        guard.invalidate(TENANT_ID);
        when(workspaceClient.getEntitlements(TENANT_ID)).thenThrow(new RuntimeException("connection refused"));
        assertThat(guard.checkFeature(TENANT_ID, "SLA_POLICIES"))
                .isEqualTo(PlanEntitlementGuard.FeatureCheckResult.UNAVAILABLE);
        assertThat(guard.hasFeature(TENANT_ID, "SLA_POLICIES")).isFalse();
    }

    @Test
    void officeHoursEvaluatorBypassesWhenFeatureNotEntitled() {
        PlanEntitlementGuard guard = mock(PlanEntitlementGuard.class);
        OfficeHoursEvaluator evaluator = new OfficeHoursEvaluator(guard);

        TeamInbox inbox = TeamInbox.builder()
                .id("inbox-1")
                .tenantId(TENANT_ID)
                .officeHoursEnabled(true)
                .workingDays("MON,TUE,WED,THU,FRI")
                .startTime("09:00")
                .endTime("17:00")
                .timezone("UTC")
                .build();

        // Saturday 22:00 UTC is outside office hours
        Instant saturdayNight = Instant.parse("2026-12-12T22:00:00Z");

        when(guard.hasFeature(TENANT_ID, "OFFICE_HOURS")).thenReturn(false);
        assertThat(evaluator.isOutsideOfficeHours(inbox, saturdayNight)).isFalse();

        when(guard.hasFeature(TENANT_ID, "OFFICE_HOURS")).thenReturn(true);
        assertThat(evaluator.isOutsideOfficeHours(inbox, saturdayNight)).isTrue();
    }

    @Test
    void slaClockServiceSkipsAttachingNewSlaWhenFeatureNotEntitled() {
        PlanEntitlementGuard guard = mock(PlanEntitlementGuard.class);
        when(guard.hasFeature(TENANT_ID, "SLA_POLICIES")).thenReturn(false);

        SlaClockService service = new SlaClockService(
                slaRepository, targetRepository, policyRepository, metricsRepository,
                conversationRepository, new BusinessHoursCalculator(new OfficeHoursEvaluator()),
                realtimePublisher, new SlaMapper(), FIXED_CLOCK, guard);

        Conversation conversation = Conversation.builder()
                .id("conv-1")
                .tenantId(TENANT_ID)
                .status(ConversationStatus.PENDING_AGENT)
                .build();
        when(slaRepository.findById("conv-1")).thenReturn(Optional.empty());

        service.onTransition(conversation, ConversationStatus.BOT_HANDLED);

        verifyNoInteractions(policyRepository);
        verify(slaRepository, never()).save(any());
    }

    @Test
    void slaBreachJobCancelsOnDeniedAndDefersOnUnavailable() {
        PlanEntitlementGuard guard = mock(PlanEntitlementGuard.class);
        when(guard.checkFeature(TENANT_ID, "SLA_POLICIES"))
                .thenReturn(PlanEntitlementGuard.FeatureCheckResult.DENIED);

        SlaBreachJob job = new SlaBreachJob(
                targetRepository, slaRepository, realtimePublisher, new SlaMapper(), FIXED_CLOCK, guard);

        ConversationSlaTarget overdue = ConversationSlaTarget.builder()
                .id("target-1")
                .sla(ConversationSla.builder().conversationId("conv-1").build())
                .tenantId(TENANT_ID)
                .metric(SlaMetric.FIRST_RESPONSE)
                .status(SlaTargetStatus.ACTIVE)
                .dueAt(FIXED_CLOCK.instant().minusSeconds(60))
                .build();
        when(targetRepository.findTop500ByStatusAndDueAtLessThanEqualOrderByDueAtAsc(
                eq(SlaTargetStatus.ACTIVE), eq(FIXED_CLOCK.instant())))
                .thenReturn(List.of(overdue));

        job.markBreached();

        assertThat(overdue.getStatus()).isEqualTo(SlaTargetStatus.CANCELLED);
        assertThat(overdue.getCompletedAt()).isEqualTo(FIXED_CLOCK.instant());
        verify(targetRepository).save(overdue);
        verifyNoInteractions(realtimePublisher);

        // When workspace-service is UNAVAILABLE, leave ACTIVE untouched to retry on next poll
        ConversationSlaTarget transientTarget = ConversationSlaTarget.builder()
                .id("target-2")
                .sla(ConversationSla.builder().conversationId("conv-2").build())
                .tenantId("tenant-transient")
                .metric(SlaMetric.FIRST_RESPONSE)
                .status(SlaTargetStatus.ACTIVE)
                .dueAt(FIXED_CLOCK.instant().minusSeconds(60))
                .build();
        when(guard.checkFeature("tenant-transient", "SLA_POLICIES"))
                .thenReturn(PlanEntitlementGuard.FeatureCheckResult.UNAVAILABLE);
        when(targetRepository.findTop500ByStatusAndDueAtLessThanEqualOrderByDueAtAsc(
                eq(SlaTargetStatus.ACTIVE), eq(FIXED_CLOCK.instant())))
                .thenReturn(List.of(transientTarget));

        job.markBreached();

        assertThat(transientTarget.getStatus()).isEqualTo(SlaTargetStatus.ACTIVE);
        assertThat(transientTarget.getCompletedAt()).isNull();
        verify(targetRepository, never()).save(transientTarget);
    }

    @Test
    void outboundCampaignRunnerPausesOnDeniedAndDefersOnUnavailable() {
        PlanEntitlementGuard guard = mock(PlanEntitlementGuard.class);
        when(guard.checkFeature(TENANT_ID, "OUTBOUND"))
                .thenReturn(PlanEntitlementGuard.FeatureCheckResult.DENIED);
        when(transactionManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));

        OutboundCampaign campaign = OutboundCampaign.builder()
                .id("camp-1")
                .tenantId(TENANT_ID)
                .status(CampaignStatus.SCHEDULED)
                .build();
        when(campaignRepository.findById("camp-1")).thenReturn(Optional.of(campaign));

        OutboundCampaignRunner runner = new OutboundCampaignRunner(
                campaignRepository, recipientRepository, conversationRepository,
                audienceResolver, senderValidator, List.of(), transactionManager,
                FIXED_CLOCK, 10, 20, 15, guard);

        boolean claimed = runner.claim("camp-1");

        assertThat(claimed).isFalse();
        verify(campaignRepository).pauseById("camp-1", FIXED_CLOCK.instant());
        verify(campaignRepository, never()).claimDue(any(), any());

        // When UNAVAILABLE, defer without pausing or claiming
        when(guard.checkFeature(TENANT_ID, "OUTBOUND"))
                .thenReturn(PlanEntitlementGuard.FeatureCheckResult.UNAVAILABLE);
        boolean claimedUnavailable = runner.claim("camp-1");
        assertThat(claimedUnavailable).isFalse();
        verify(campaignRepository, times(1)).pauseById("camp-1", FIXED_CLOCK.instant());
        verify(campaignRepository, never()).claimDue(any(), any());
    }

    @Test
    void entitlementChangedListenerAutoPausesAndCancelsOnlyOnDeniedNotOnUnavailable() {
        PlanEntitlementGuard guard = mock(PlanEntitlementGuard.class);
        when(guard.checkFeature(TENANT_ID, "OUTBOUND"))
                .thenReturn(PlanEntitlementGuard.FeatureCheckResult.DENIED);
        when(guard.checkFeature(TENANT_ID, "SLA_POLICIES"))
                .thenReturn(PlanEntitlementGuard.FeatureCheckResult.DENIED);
        when(campaignRepository.pauseScheduledByTenantId(eq(TENANT_ID), any())).thenReturn(2);
        when(targetRepository.cancelActiveByTenantId(eq(TENANT_ID), any())).thenReturn(3);

        SubscriptionEntitlementChangedListener listener = new SubscriptionEntitlementChangedListener(
                guard, new ObjectMapper(), campaignRepository, targetRepository);

        String payload = "{\"tenantId\":\"" + TENANT_ID + "\"}";
        listener.onMessage(new Message(payload.getBytes(StandardCharsets.UTF_8)));

        verify(guard).invalidate(TENANT_ID);
        verify(campaignRepository).pauseScheduledByTenantId(eq(TENANT_ID), any());
        verify(targetRepository).cancelActiveByTenantId(eq(TENANT_ID), any());

        // Transient outage must NOT pause campaigns or cancel active SLA targets
        when(guard.checkFeature("tenant-outage", "OUTBOUND"))
                .thenReturn(PlanEntitlementGuard.FeatureCheckResult.UNAVAILABLE);
        when(guard.checkFeature("tenant-outage", "SLA_POLICIES"))
                .thenReturn(PlanEntitlementGuard.FeatureCheckResult.UNAVAILABLE);
        listener.onMessage(new Message("{\"tenantId\":\"tenant-outage\"}".getBytes(StandardCharsets.UTF_8)));

        verify(guard).invalidate("tenant-outage");
        verify(campaignRepository, never()).pauseScheduledByTenantId(eq("tenant-outage"), any());
        verify(targetRepository, never()).cancelActiveByTenantId(eq("tenant-outage"), any());
    }

    @Test
    void entitlementChangedListenerHandlesMalformedEventGracefully() {
        PlanEntitlementGuard guard = mock(PlanEntitlementGuard.class);
        SubscriptionEntitlementChangedListener listener = new SubscriptionEntitlementChangedListener(
                guard, new ObjectMapper(), campaignRepository, targetRepository);

        listener.onMessage(new Message("not-valid-json".getBytes(StandardCharsets.UTF_8)));

        verifyNoInteractions(guard, campaignRepository, targetRepository);
    }
}
