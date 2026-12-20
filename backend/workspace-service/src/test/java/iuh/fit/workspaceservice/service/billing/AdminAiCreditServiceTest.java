package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.config.SubscriptionEventsConfig;
import iuh.fit.workspaceservice.dto.request.AdjustAiCreditsRequest;
import iuh.fit.workspaceservice.dto.response.AiCreditAdjustmentResponse;
import iuh.fit.workspaceservice.model.billing.TenantAiCreditAdjustment;
import iuh.fit.workspaceservice.repository.TenantRepository;
import iuh.fit.workspaceservice.repository.billing.TenantAiCreditAdjustmentRepository;
import iuh.fit.workspaceservice.security.AdminActor;
import iuh.fit.workspaceservice.security.AdminAuditRecorder;
import iuh.fit.workspaceservice.security.AdminSystemRole;
import iuh.fit.workspaceservice.security.TenantAdminAction;
import iuh.fit.workspaceservice.service.TenantCacheEvictor;
import iuh.fit.workspaceservice.service.TenantCacheKeys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AdminAiCreditServiceTest {

    private TenantRepository tenantRepository;
    private TenantAiCreditAdjustmentRepository adjustmentRepository;
    private AdminAuditRecorder auditRecorder;
    private TenantCacheEvictor cacheEvictor;
    private RabbitTemplate rabbitTemplate;
    private AdminAiCreditService service;

    private final AdminActor superAdmin = new AdminActor("admin-1", "super@nexushub.test", AdminSystemRole.SUPER_ADMIN);
    private final AdminActor supportAdmin = new AdminActor("support-1", "support@nexushub.test", AdminSystemRole.SUPPORT_ADMIN);

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        tenantRepository = mock(TenantRepository.class);
        adjustmentRepository = mock(TenantAiCreditAdjustmentRepository.class);
        auditRecorder = mock(AdminAuditRecorder.class);
        cacheEvictor = mock(TenantCacheEvictor.class);
        rabbitTemplate = mock(RabbitTemplate.class);
        ObjectProvider<RabbitTemplate> rabbitProvider = mock(ObjectProvider.class);
        when(rabbitProvider.getIfAvailable()).thenReturn(rabbitTemplate);
        service = new AdminAiCreditService(
                tenantRepository,
                adjustmentRepository,
                auditRecorder,
                cacheEvictor,
                rabbitProvider);
    }

    @Test
    void superAdminCanAdjustAiCreditsWithReasonAuditLogAndCacheInvalidation() {
        LocalDateTime expiresAt = LocalDateTime.now(ZoneOffset.UTC).plusDays(7);
        when(tenantRepository.existsById("tenant-a")).thenReturn(true);
        when(adjustmentRepository.sumActiveDeltaForPeriodOrAll(eq("tenant-a"), any(), any(LocalDateTime.class)))
                .thenReturn(100L);
        when(adjustmentRepository.save(any(TenantAiCreditAdjustment.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        AiCreditAdjustmentResponse res = service.adjustAiCredits(
                "tenant-a",
                new AdjustAiCreditsRequest(500L, expiresAt, "Enterprise onboarding bonus"),
                superAdmin);

        assertThat(res.tenantId()).isEqualTo("tenant-a");
        assertThat(res.creditsDelta()).isEqualTo(500L);
        assertThat(res.activeDeltaTotal()).isEqualTo(600L);
        assertThat(res.expiresAt()).isEqualTo(expiresAt);
        assertThat(res.actorUserId()).isEqualTo("admin-1");

        verify(auditRecorder).record(
                eq(superAdmin),
                eq(TenantAdminAction.UPDATE_TENANT_QUOTA),
                eq("tenant-a"),
                eq("aiCreditsDelta=100"),
                eq("aiCreditsDelta=600,appliedDelta=500,expiresAt=" + expiresAt),
                eq("Enterprise onboarding bonus"));
        verify(cacheEvictor).evictAfterCommit(TenantCacheKeys.CONFIG_PREFIX + "tenant-a");
        verify(rabbitTemplate).convertAndSend(
                eq(SubscriptionEventsConfig.EXCHANGE),
                eq(SubscriptionEventsConfig.ENTITLEMENTS_CHANGED),
                eq(Map.of("tenantId", "tenant-a", "reason", "AI_CREDITS_ADJUSTED")));
    }

    @Test
    void supportAdminIsRejectedWithForbidden() {
        assertThatThrownBy(() -> service.adjustAiCredits(
                "tenant-a",
                new AdjustAiCreditsRequest(200L, null, "Need more credits"),
                supportAdmin))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.FORBIDDEN));

        verifyNoInteractions(adjustmentRepository, auditRecorder, cacheEvictor, rabbitTemplate);
    }

    @Test
    void blankReasonOrZeroDeltaOrPastExpiryIsRejectedWithBadRequest() {
        assertThatThrownBy(() -> service.adjustAiCredits(
                "tenant-a",
                new AdjustAiCreditsRequest(200L, null, "   "),
                superAdmin))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> service.adjustAiCredits(
                "tenant-a",
                new AdjustAiCreditsRequest(0L, null, "Zero delta"),
                superAdmin))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        LocalDateTime past = LocalDateTime.now(ZoneOffset.UTC).minusHours(1);
        assertThatThrownBy(() -> service.adjustAiCredits(
                "tenant-a",
                new AdjustAiCreditsRequest(200L, past, "Expired bonus"),
                superAdmin))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
    }
}

