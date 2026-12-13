package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.dto.response.AdminTenantSubscriptionResponse;
import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.billing.BillingCycle;
import iuh.fit.workspaceservice.model.billing.PlanVersion;
import iuh.fit.workspaceservice.model.billing.SubscriptionAccessMode;
import iuh.fit.workspaceservice.model.billing.SubscriptionChange;
import iuh.fit.workspaceservice.model.billing.SubscriptionChangeStatus;
import iuh.fit.workspaceservice.model.billing.SubscriptionChangeType;
import iuh.fit.workspaceservice.model.billing.SubscriptionPlan;
import iuh.fit.workspaceservice.model.billing.SubscriptionStatus;
import iuh.fit.workspaceservice.model.billing.TenantSubscription;
import iuh.fit.workspaceservice.repository.TenantRepository;
import iuh.fit.workspaceservice.repository.billing.BillingOrderRepository;
import iuh.fit.workspaceservice.repository.billing.PaymentTransactionRepository;
import iuh.fit.workspaceservice.repository.billing.SubscriptionChangeRepository;
import iuh.fit.workspaceservice.repository.billing.TenantSubscriptionRepository;
import iuh.fit.workspaceservice.security.AdminAuditRecorder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminSubscriptionServiceReadTest {

    @Mock
    private TenantRepository tenantRepository;
    @Mock
    private TenantSubscriptionRepository subscriptionRepository;
    @Mock
    private SubscriptionChangeRepository changeRepository;
    @Mock
    private BillingOrderRepository billingOrderRepository;
    @Mock
    private PaymentTransactionRepository paymentTransactionRepository;
    @Mock
    private EntitlementService entitlementService;
    @Mock
    private PlanDowngradeQuotaValidator quotaValidator;
    @Mock
    private SubscriptionService subscriptionService;
    @Mock
    private AdminAuditRecorder adminAuditRecorder;

    private AdminSubscriptionService service;

    @BeforeEach
    void setUp() {
        service = new AdminSubscriptionService(
                tenantRepository,
                subscriptionRepository,
                changeRepository,
                billingOrderRepository,
                paymentTransactionRepository,
                entitlementService,
                quotaValidator,
                subscriptionService,
                adminAuditRecorder,
                null);
    }

    @Test
    void getSubscription_throws404_whenTenantMissing() {
        when(tenantRepository.existsById("missing")).thenReturn(false);

        assertThatThrownBy(() -> service.getSubscription("missing"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.NOT_FOUND));

        verifyNoInteractions(subscriptionRepository, entitlementService, quotaValidator);
    }

    @Test
    void getSubscription_returnsNotConfiguredWithoutWritingDb_whenNoSubscriptionRow() {
        when(tenantRepository.existsById("t-1")).thenReturn(true);
        when(subscriptionRepository.findByTenantId("t-1")).thenReturn(Optional.empty());

        AdminTenantSubscriptionResponse response = service.getSubscription("t-1");

        assertThat(response.configured()).isFalse();
        assertThat(response.effectiveStatus()).isEqualTo("NOT_CONFIGURED");
        assertThat(response.accessMode()).isEqualTo("NOT_CONFIGURED");
        assertThat(response.overview()).isNull();
        assertThat(response.scheduledChange()).isNull();
        assertThat(response.quotas()).isEmpty();
        verify(subscriptionRepository, never()).save(any());
        verifyNoInteractions(entitlementService, quotaValidator);
    }

    @Test
    void getSubscription_reportsPerQuotaAvailabilityWithoutFakeZeros() {
        String tenantId = "t-2";
        Tenant tenant = Tenant.builder().id(tenantId).name("Acme").build();
        PlanVersion expert = planVersion("EXPERT", "Expert", 1);
        PlanVersion essential = planVersion("ESSENTIAL", "Essential", 1);
        LocalDateTime now = LocalDateTime.now();

        TenantSubscription sub = TenantSubscription.builder()
                .id("sub-1")
                .tenant(tenant)
                .currentPlanVersion(expert)
                .status(SubscriptionStatus.ACTIVE)
                .billingCycle(BillingCycle.MONTHLY)
                .currentPeriodStart(now.minusDays(5))
                .currentPeriodEnd(now.plusDays(25))
                .build();

        SubscriptionChange scheduled = SubscriptionChange.builder()
                .id("chg-1")
                .tenantSubscription(sub)
                .targetPlanVersion(essential)
                .targetBillingCycle(BillingCycle.MONTHLY)
                .changeType(SubscriptionChangeType.DOWNGRADE)
                .status(SubscriptionChangeStatus.SCHEDULED)
                .effectiveAt(now.plusDays(25))
                .requestedAt(now.minusDays(1))
                .build();

        Map<String, ResolvedEntitlements.QuotaValue> quotas = new LinkedHashMap<>();
        quotas.put("MAX_AGENTS", new ResolvedEntitlements.QuotaValue(1L, false));
        quotas.put("MAX_BRANDS", new ResolvedEntitlements.QuotaValue(null, true));
        quotas.put("MAX_TEAM_INBOXES", new ResolvedEntitlements.QuotaValue(1L, false));
        quotas.put("MAX_CHANNELS", new ResolvedEntitlements.QuotaValue(3L, false));
        quotas.put("MAX_KB_SIZE_MB", new ResolvedEntitlements.QuotaValue(100L, false));

        when(tenantRepository.existsById(tenantId)).thenReturn(true);
        when(subscriptionRepository.findByTenantId(tenantId)).thenReturn(Optional.of(sub));
        when(entitlementService.resolve(tenantId)).thenReturn(new ResolvedEntitlements(
                "EXPERT", 1, SubscriptionStatus.ACTIVE, SubscriptionAccessMode.FULL, Map.of(), quotas));
        when(changeRepository.findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                tenantId, SubscriptionChangeStatus.SCHEDULED)).thenReturn(Optional.of(scheduled));

        // Simulate knowledge-service and channel-service unavailable (keys absent from map)
        Map<String, Long> partialUsage = new LinkedHashMap<>();
        partialUsage.put("MAX_BRANDS", 2L);
        partialUsage.put("MAX_AGENTS", 3L); // exceeds limit 1
        partialUsage.put("MAX_TEAM_INBOXES", 1L);
        when(quotaValidator.collectSummaryUsage(tenantId)).thenReturn(partialUsage);

        AdminTenantSubscriptionResponse response = service.getSubscription(tenantId);

        assertThat(response.configured()).isTrue();
        assertThat(response.effectiveStatus()).isEqualTo("ACTIVE");
        assertThat(response.accessMode()).isEqualTo("FULL");
        assertThat(response.overview().scheduledPlanCode()).isEqualTo("ESSENTIAL");
        assertThat(response.scheduledChange()).isNotNull();
        assertThat(response.scheduledChange().targetPlanCode()).isEqualTo("ESSENTIAL");

        var byKey = response.quotas().stream()
                .collect(java.util.stream.Collectors.toMap(AdminTenantSubscriptionResponse.QuotaItem::quotaKey, q -> q));

        assertThat(byKey.get("MAX_AGENTS").available()).isTrue();
        assertThat(byKey.get("MAX_AGENTS").used()).isEqualTo(3L);
        assertThat(byKey.get("MAX_AGENTS").exceeded()).isTrue();

        assertThat(byKey.get("MAX_BRANDS").available()).isTrue();
        assertThat(byKey.get("MAX_BRANDS").unlimited()).isTrue();
        assertThat(byKey.get("MAX_BRANDS").exceeded()).isFalse();

        assertThat(byKey.get("MAX_CHANNELS").available()).isFalse();
        assertThat(byKey.get("MAX_CHANNELS").used()).isNull();
        assertThat(byKey.get("MAX_CHANNELS").exceeded()).isFalse();

        assertThat(byKey.get("MAX_KB_SIZE_MB").available()).isFalse();
        assertThat(byKey.get("MAX_KB_SIZE_MB").used()).isNull();
        verify(subscriptionRepository, never()).save(any());
    }

    @Test
    void getSubscription_computesExpiredEffectiveStatusInMemory_forExpiredTrial() {
        String tenantId = "t-3";
        Tenant tenant = Tenant.builder().id(tenantId).name("TrialCo").build();
        PlanVersion essential = planVersion("ESSENTIAL", "Essential", 1);
        LocalDateTime now = LocalDateTime.now();

        TenantSubscription sub = TenantSubscription.builder()
                .id("sub-3")
                .tenant(tenant)
                .currentPlanVersion(essential)
                .status(SubscriptionStatus.TRIAL)
                .trialStartedAt(now.minusDays(20))
                .trialEndsAt(now.minusDays(6))
                .currentPeriodStart(now.minusDays(20))
                .currentPeriodEnd(now.minusDays(6))
                .build();

        when(tenantRepository.existsById(tenantId)).thenReturn(true);
        when(subscriptionRepository.findByTenantId(tenantId)).thenReturn(Optional.of(sub));
        when(entitlementService.resolve(tenantId)).thenReturn(new ResolvedEntitlements(
                "ESSENTIAL", 1, SubscriptionStatus.TRIAL, SubscriptionAccessMode.EXPIRED_RECOVERY, Map.of(), Map.of()));
        when(changeRepository.findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                tenantId, SubscriptionChangeStatus.SCHEDULED)).thenReturn(Optional.empty());
        when(quotaValidator.collectSummaryUsage(tenantId)).thenReturn(Map.of());

        AdminTenantSubscriptionResponse response = service.getSubscription(tenantId);

        assertThat(response.effectiveStatus()).isEqualTo("EXPIRED");
        assertThat(response.overview().storedStatus()).isEqualTo("TRIAL");
        assertThat(response.accessMode()).isEqualTo("EXPIRED_RECOVERY");
        verify(subscriptionRepository, never()).save(any());
    }

    private PlanVersion planVersion(String code, String name, int version) {
        SubscriptionPlan plan = SubscriptionPlan.builder()
                .id("plan-" + code)
                .code(code)
                .name(name)
                .build();
        return PlanVersion.builder()
                .id("ver-" + code + "-" + version)
                .plan(plan)
                .versionNumber(version)
                .build();
    }
}

