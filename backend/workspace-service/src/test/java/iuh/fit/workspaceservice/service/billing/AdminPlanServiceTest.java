package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.config.SubscriptionEventsConfig;
import iuh.fit.workspaceservice.dto.request.UpdateAdminPlanRequest;
import iuh.fit.workspaceservice.dto.response.AdminPlanResponse;
import iuh.fit.workspaceservice.event.SubscriptionEntitlementChangedEvent;
import iuh.fit.workspaceservice.model.billing.*;
import iuh.fit.workspaceservice.repository.billing.*;
import iuh.fit.workspaceservice.security.AdminActor;
import iuh.fit.workspaceservice.security.AdminAuditRecorder;
import iuh.fit.workspaceservice.security.AdminSystemRole;
import iuh.fit.workspaceservice.security.TenantAdminAction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminPlanServiceTest {

    @Mock private SubscriptionPlanRepository planRepository;
    @Mock private PlanVersionRepository versionRepository;
    @Mock private PlanPriceRepository priceRepository;
    @Mock private FeatureDefinitionRepository featureDefinitionRepository;
    @Mock private PlanFeatureGrantRepository featureGrantRepository;
    @Mock private QuotaDefinitionRepository quotaDefinitionRepository;
    @Mock private PlanQuotaLimitRepository quotaLimitRepository;
    @Mock private TenantSubscriptionRepository subscriptionRepository;
    @Mock private AdminAuditRecorder auditRecorder;
    @Mock private RabbitTemplate rabbitTemplate;

    private AdminPlanService service;
    private SubscriptionPlan plan;
    private PlanVersion version;
    private AdminActor superAdmin;

    @BeforeEach
    void setUp() {
        service = new AdminPlanService(
                planRepository, versionRepository, priceRepository,
                featureDefinitionRepository, featureGrantRepository,
                quotaDefinitionRepository, quotaLimitRepository,
                subscriptionRepository, auditRecorder, rabbitTemplate);
        plan = SubscriptionPlan.builder()
                .id("plan-1").code("ESSENTIAL").name("Essential").description("Starter").tierRank(10).active(true).build();
        version = PlanVersion.builder()
                .id("ver-1").plan(plan).versionNumber(1).status(PlanVersionStatus.PUBLISHED)
                .effectiveFrom(LocalDateTime.now()).build();
        superAdmin = new AdminActor("admin-1", "admin@nexushub.io", AdminSystemRole.SUPER_ADMIN);
    }

    @Test
    void updatePlanUpdatesMetadataPriceQuotaFeatureAndPublishesEntitlementEvents() {
        FeatureDefinition slaFeature = FeatureDefinition.builder()
                .id("f-1").featureKey("SLA_POLICIES").displayName("SLA policies").owningService("conversation-service").build();
        PlanFeatureGrant slaGrant = PlanFeatureGrant.builder()
                .id("g-1").planVersion(version).feature(slaFeature).enabled(false).build();
        QuotaDefinition agentsQuota = QuotaDefinition.builder()
                .id("q-1").quotaKey("MAX_AGENTS").displayName("Active teammates").unit("AGENTS").owningService("membership-service").build();
        PlanQuotaLimit agentsLimit = PlanQuotaLimit.builder()
                .id("ql-1").planVersion(version).quota(agentsQuota).limitValue(5L).unlimited(false).build();

        when(planRepository.findById("plan-1")).thenReturn(Optional.of(plan));
        when(versionRepository.findFirstByPlanCodeIgnoreCaseAndStatusOrderByVersionNumberDesc("ESSENTIAL", PlanVersionStatus.PUBLISHED))
                .thenReturn(Optional.of(version));
        when(priceRepository.findByPlanVersionIdOrderByBillingCycleAscCurrencyAsc("ver-1")).thenReturn(List.of());
        when(priceRepository.findByPlanVersionIdAndBillingCycleAndCurrencyIgnoreCase("ver-1", BillingCycle.MONTHLY, "VND"))
                .thenReturn(Optional.empty());
        when(quotaLimitRepository.findByPlanVersionId("ver-1")).thenReturn(List.of(agentsLimit));
        when(quotaDefinitionRepository.findByQuotaKey("MAX_AGENTS")).thenReturn(Optional.of(agentsQuota));
        when(featureGrantRepository.findByPlanVersionId("ver-1")).thenReturn(List.of(slaGrant));
        when(featureDefinitionRepository.findByFeatureKey("SLA_POLICIES")).thenReturn(Optional.of(slaFeature));
        when(subscriptionRepository.countByCurrentPlanVersion_Plan_Id("plan-1")).thenReturn(2L);
        when(subscriptionRepository.findTenantIdsByPlanId("plan-1")).thenReturn(List.of("t-1", "t-2"));

        UpdateAdminPlanRequest req = new UpdateAdminPlanRequest(
                "Essential Plus",
                "Updated desc",
                true,
                List.of(new UpdateAdminPlanRequest.PriceUpdate(
                        BillingCycle.MONTHLY, "VND", 299000L, new java.math.BigDecimal("10"), new java.math.BigDecimal("8"), true)),
                List.of(new UpdateAdminPlanRequest.QuotaUpdate("MAX_AGENTS", 10L, false)),
                List.of(new UpdateAdminPlanRequest.FeatureUpdate("SLA_POLICIES", true)),
                "Điều chỉnh giá Q4");

        AdminPlanResponse updated = service.updatePlan("plan-1", req, superAdmin);

        assertThat(updated.name()).isEqualTo("Essential Plus");
        assertThat(agentsLimit.getLimitValue()).isEqualTo(10L);
        assertThat(slaGrant.isEnabled()).isTrue();
        verify(priceRepository).save(argThat(p -> p.getAmountMinor() == 299000L
                && p.getBillingCycle() == BillingCycle.MONTHLY
                && p.getDiscountPercent().compareTo(new java.math.BigDecimal("10.00")) == 0
                && p.getTaxPercent().compareTo(new java.math.BigDecimal("8.00")) == 0));
        verify(auditRecorder).record(eq(superAdmin), eq(TenantAdminAction.UPDATE_SUBSCRIPTION_PLAN), eq("PLAN"), eq("plan-1"),
                anyString(), anyString(), eq("Điều chỉnh giá Q4"));
        verify(rabbitTemplate, times(2)).convertAndSend(
                eq(SubscriptionEventsConfig.EXCHANGE),
                eq(SubscriptionEventsConfig.ENTITLEMENTS_CHANGED),
                any(SubscriptionEntitlementChangedEvent.class));
    }

    @Test
    void updatePlanRejectsDisablingCoreInboxFeature() {
        when(planRepository.findById("plan-1")).thenReturn(Optional.of(plan));
        when(versionRepository.findFirstByPlanCodeIgnoreCaseAndStatusOrderByVersionNumberDesc("ESSENTIAL", PlanVersionStatus.PUBLISHED))
                .thenReturn(Optional.of(version));
        when(priceRepository.findByPlanVersionIdOrderByBillingCycleAscCurrencyAsc("ver-1")).thenReturn(List.of());
        when(quotaLimitRepository.findByPlanVersionId("ver-1")).thenReturn(List.of());
        when(featureGrantRepository.findByPlanVersionId("ver-1")).thenReturn(List.of());

        UpdateAdminPlanRequest req = new UpdateAdminPlanRequest(
                null, null, null, null, null,
                List.of(new UpdateAdminPlanRequest.FeatureUpdate("CORE_INBOX", false)),
                "Try disabling core");

        assertThatThrownBy(() -> service.updatePlan("plan-1", req, superAdmin))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("CORE_INBOX");
        verifyNoInteractions(auditRecorder);
    }

    @Test
    void updatePlanRejectsBlankReason() {
        UpdateAdminPlanRequest req = new UpdateAdminPlanRequest("New", null, null, null, null, null, "   ");
        assertThatThrownBy(() -> service.updatePlan("plan-1", req, superAdmin))
                .isInstanceOf(ResponseStatusException.class);
        verifyNoInteractions(planRepository, auditRecorder);
    }

    @Test
    void updatePlanRejectsRoundingTotalToZero() {
        when(planRepository.findById("plan-1")).thenReturn(Optional.of(plan));
        when(versionRepository.findFirstByPlanCodeIgnoreCaseAndStatusOrderByVersionNumberDesc("ESSENTIAL", PlanVersionStatus.PUBLISHED))
                .thenReturn(Optional.of(version));
        when(priceRepository.findByPlanVersionIdOrderByBillingCycleAscCurrencyAsc("ver-1")).thenReturn(List.of());
        when(quotaLimitRepository.findByPlanVersionId("ver-1")).thenReturn(List.of());
        when(featureGrantRepository.findByPlanVersionId("ver-1")).thenReturn(List.of());

        UpdateAdminPlanRequest req = new UpdateAdminPlanRequest(
                null, null, null,
                List.of(new UpdateAdminPlanRequest.PriceUpdate(
                        BillingCycle.MONTHLY, "VND", 10L, new java.math.BigDecimal("99.99"), java.math.BigDecimal.ZERO, true)),
                null, null,
                "Too large discount on small amount");

        assertThatThrownBy(() -> service.updatePlan("plan-1", req, superAdmin))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("lớn hơn 0");
        verify(priceRepository, never()).save(any());
        verifyNoInteractions(auditRecorder);
    }

    @Test
    void updatePlanRejectsActiveZeroPrice() {
        when(planRepository.findById("plan-1")).thenReturn(Optional.of(plan));
        when(versionRepository.findFirstByPlanCodeIgnoreCaseAndStatusOrderByVersionNumberDesc("ESSENTIAL", PlanVersionStatus.PUBLISHED))
                .thenReturn(Optional.of(version));
        when(priceRepository.findByPlanVersionIdOrderByBillingCycleAscCurrencyAsc("ver-1")).thenReturn(List.of());
        when(quotaLimitRepository.findByPlanVersionId("ver-1")).thenReturn(List.of());
        when(featureGrantRepository.findByPlanVersionId("ver-1")).thenReturn(List.of());

        UpdateAdminPlanRequest req = new UpdateAdminPlanRequest(
                null, null, null,
                List.of(new UpdateAdminPlanRequest.PriceUpdate(
                        BillingCycle.MONTHLY, "VND", 0L, java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO, true)),
                null, null,
                "Zero active price");

        assertThatThrownBy(() -> service.updatePlan("plan-1", req, superAdmin))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("lớn hơn 0");
        verify(priceRepository, never()).save(any());
        verifyNoInteractions(auditRecorder);
    }

    @Test
    void updatePlanAuditRecordsTaxAndDiscountChanges() {
        PlanPrice existing = PlanPrice.builder()
                .id("price-1")
                .planVersion(version)
                .billingCycle(BillingCycle.MONTHLY)
                .currency("VND")
                .amountMinor(499000L)
                .discountPercent(java.math.BigDecimal.ZERO)
                .taxPercent(java.math.BigDecimal.ZERO)
                .active(true)
                .build();

        when(planRepository.findById("plan-1")).thenReturn(Optional.of(plan));
        when(versionRepository.findFirstByPlanCodeIgnoreCaseAndStatusOrderByVersionNumberDesc("ESSENTIAL", PlanVersionStatus.PUBLISHED))
                .thenReturn(Optional.of(version));
        when(priceRepository.findByPlanVersionIdOrderByBillingCycleAscCurrencyAsc("ver-1"))
                .thenReturn(List.of(existing));
        when(priceRepository.findByPlanVersionIdAndBillingCycleAndCurrencyIgnoreCase("ver-1", BillingCycle.MONTHLY, "VND"))
                .thenReturn(Optional.of(existing));
        when(quotaLimitRepository.findByPlanVersionId("ver-1")).thenReturn(List.of());
        when(featureGrantRepository.findByPlanVersionId("ver-1")).thenReturn(List.of());
        when(subscriptionRepository.countByCurrentPlanVersion_Plan_Id("plan-1")).thenReturn(1L);
        when(subscriptionRepository.findTenantIdsByPlanId("plan-1")).thenReturn(List.of());

        UpdateAdminPlanRequest req = new UpdateAdminPlanRequest(
                null, null, null,
                List.of(new UpdateAdminPlanRequest.PriceUpdate(
                        BillingCycle.MONTHLY, "VND", 499000L, java.math.BigDecimal.ZERO, new java.math.BigDecimal("8"), true)),
                null, null,
                "Bật thuế VAT 8%");

        service.updatePlan("plan-1", req, superAdmin);

        verify(auditRecorder).record(
                eq(superAdmin),
                eq(TenantAdminAction.UPDATE_SUBSCRIPTION_PLAN),
                eq("PLAN"),
                eq("plan-1"),
                argThat(before -> before.contains("tax=0.00%") && before.contains("total=499000")),
                argThat(after -> after.contains("tax=8.00%") && after.contains("total=538920")),
                eq("Bật thuế VAT 8%"));
    }
}
