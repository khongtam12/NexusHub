package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.client.ChannelUsageClient;
import iuh.fit.workspaceservice.client.ConversationUsageClient;
import iuh.fit.workspaceservice.client.KnowledgeUsageClient;
import iuh.fit.workspaceservice.client.MembershipClient;
import iuh.fit.workspaceservice.dto.response.AdminTenantMemberResponse;
import iuh.fit.workspaceservice.dto.response.QuotaViolation;
import iuh.fit.workspaceservice.dto.response.SubscriptionChangePreviewResponse;
import iuh.fit.workspaceservice.model.billing.BillingCycle;
import iuh.fit.workspaceservice.model.billing.PlanQuotaLimit;
import iuh.fit.workspaceservice.model.billing.PlanVersion;
import iuh.fit.workspaceservice.model.billing.QuotaDefinition;
import iuh.fit.workspaceservice.repository.BrandRepository;
import iuh.fit.workspaceservice.repository.billing.PlanQuotaLimitRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PlanDowngradeQuotaValidatorPhase2Test {
    private static final String TENANT_ID = "tenant-p2";
    private static final long MB = 1024L * 1024L;

    @Mock
    PlanQuotaLimitRepository quotaLimitRepository;
    @Mock
    BrandRepository brandRepository;
    @Mock
    MembershipClient membershipClient;
    @Mock
    ChannelUsageClient channelUsageClient;
    @Mock
    ConversationUsageClient conversationUsageClient;
    @Mock
    KnowledgeUsageClient knowledgeUsageClient;
    @InjectMocks
    PlanDowngradeQuotaValidator validator;

    @Test
    void detectsAllFiveQuotaViolationsIncludingByteBoundary() {
        PlanVersion essential = PlanVersion.builder().id("pv-ess").build();
        when(quotaLimitRepository.findByPlanVersionId("pv-ess")).thenReturn(List.of(
                limit("MAX_KB_SIZE_MB", 100L, false),
                limit("MAX_AGENTS", 5L, false),
                limit("MAX_CHANNELS", 3L, false),
                limit("MAX_TEAM_INBOXES", 1L, false),
                limit("MAX_BRANDS", 1L, false)));
        // 100 MB + 1 byte must be flagged as exceeding 100 MB (ceil = 101 MB, excess =
        // 1 MB)
        when(knowledgeUsageClient.getStorageUsage(TENANT_ID))
                .thenReturn(Map.of("usedBytes", 100L * MB + 1L));
        when(membershipClient.getTeammatesByTenant(TENANT_ID)).thenReturn(List.of(
                member("ACTIVE"), member("ACTIVE"), member("ACTIVE"),
                member("ACTIVE"), member("ACTIVE"), member("ACTIVE"),
                member("INACTIVE")));
        when(channelUsageClient.getUsage(TENANT_ID)).thenReturn(Map.of("connectedChannels", 5L));
        when(conversationUsageClient.getUsage(TENANT_ID)).thenReturn(Map.of("activeTeamInboxes", 3L));
        when(brandRepository.countByTenant_IdAndArchivedAtIsNull(TENANT_ID)).thenReturn(2L);

        List<QuotaViolation> violations = validator.validateForTargetPlan(TENANT_ID, essential);

        assertThat(violations).hasSize(5);
        assertThat(violations).anySatisfy(v -> {
            assertThat(v.quotaKey()).isEqualTo("MAX_KB_SIZE_MB");
            assertThat(v.currentUsage()).isEqualTo(101L);
            assertThat(v.targetLimit()).isEqualTo(100L);
            assertThat(v.excess()).isEqualTo(1L);
        });
        assertThat(violations).anySatisfy(v -> {
            assertThat(v.quotaKey()).isEqualTo("MAX_AGENTS");
            assertThat(v.currentUsage()).isEqualTo(6L);
            assertThat(v.excess()).isEqualTo(1L);
        });
        assertThat(violations).anySatisfy(v -> {
            assertThat(v.quotaKey()).isEqualTo("MAX_CHANNELS");
            assertThat(v.excess()).isEqualTo(2L);
        });
        assertThat(violations).anySatisfy(v -> {
            assertThat(v.quotaKey()).isEqualTo("MAX_TEAM_INBOXES");
            assertThat(v.excess()).isEqualTo(2L);
        });
        assertThat(violations).anySatisfy(v -> {
            assertThat(v.quotaKey()).isEqualTo("MAX_BRANDS");
            assertThat(v.excess()).isEqualTo(1L);
        });
    }

    @Test
    void passesWhenAllUsageIsAtOrBelowTargetLimits() {
        PlanVersion essential = PlanVersion.builder().id("pv-ess").build();
        when(quotaLimitRepository.findByPlanVersionId("pv-ess")).thenReturn(List.of(
                limit("MAX_KB_SIZE_MB", 100L, false),
                limit("MAX_AGENTS", 5L, false),
                limit("MAX_CHANNELS", 3L, false),
                limit("MAX_TEAM_INBOXES", 1L, false),
                limit("MAX_BRANDS", 1L, false)));
        when(knowledgeUsageClient.getStorageUsage(TENANT_ID))
                .thenReturn(Map.of("usedBytes", 100L * MB));
        when(membershipClient.getTeammatesByTenant(TENANT_ID)).thenReturn(List.of(member("ACTIVE")));
        when(channelUsageClient.getUsage(TENANT_ID)).thenReturn(Map.of("connectedChannels", 3L));
        when(conversationUsageClient.getUsage(TENANT_ID)).thenReturn(Map.of("activeTeamInboxes", 1L));
        when(brandRepository.countByTenant_IdAndArchivedAtIsNull(TENANT_ID)).thenReturn(1L);

        assertThat(validator.validateForTargetPlan(TENANT_ID, essential)).isEmpty();
    }

    @Test
    void failsClosedWith503WhenOwningServiceIsUnavailable() {
        PlanVersion essential = PlanVersion.builder().id("pv-ess").build();
        when(quotaLimitRepository.findByPlanVersionId("pv-ess")).thenReturn(List.of(
                limit("MAX_KB_SIZE_MB", 100L, false),
                limit("MAX_AGENTS", 5L, false),
                limit("MAX_CHANNELS", 3L, false),
                limit("MAX_TEAM_INBOXES", 1L, false),
                limit("MAX_BRANDS", 1L, false)));
        when(knowledgeUsageClient.getStorageUsage(TENANT_ID))
                .thenThrow(new RuntimeException("connection refused"));

        assertThatThrownBy(() -> validator.validateForTargetPlan(TENANT_ID, essential))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(ex.getReason()).contains("USAGE_VERIFICATION_UNAVAILABLE");
                });
    }

    @Test
    void failsClosedWith503WhenRequiredQuotaIsMissingFromTargetPlan() {
        PlanVersion brokenPlan = PlanVersion.builder().id("pv-broken").build();
        when(quotaLimitRepository.findByPlanVersionId("pv-broken")).thenReturn(List.of(
                limit("MAX_KB_SIZE_MB", 100L, false)));
        when(knowledgeUsageClient.getStorageUsage(TENANT_ID))
                .thenReturn(Map.of("usedBytes", 10L * MB));

        assertThatThrownBy(() -> validator.validateForTargetPlan(TENANT_ID, brokenPlan))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(ex.getReason()).contains("PLAN_QUOTA_CONFIG_INVALID", "MAX_AGENTS");
                });
    }

    @Test
    void failsClosedWith503WhenQuotaLimitIsNegativeOrNull() {
        PlanVersion brokenPlan = PlanVersion.builder().id("pv-neg").build();
        when(quotaLimitRepository.findByPlanVersionId("pv-neg")).thenReturn(List.of(
                limit("MAX_KB_SIZE_MB", -5L, false),
                limit("MAX_AGENTS", 5L, false),
                limit("MAX_CHANNELS", 3L, false),
                limit("MAX_TEAM_INBOXES", 1L, false),
                limit("MAX_BRANDS", 1L, false)));

        assertThatThrownBy(() -> validator.validateForTargetPlan(TENANT_ID, brokenPlan))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(ex.getReason()).contains("PLAN_QUOTA_CONFIG_INVALID", "MAX_KB_SIZE_MB");
                });
    }

    @Test
    void assertPreviewEligibleRejectsIneligiblePreviewWith409() {
        SubscriptionService subService = new SubscriptionService(
                null, null, null, null, null, null, null, null, validator, null);
        SubscriptionChangePreviewResponse ineligible = new SubscriptionChangePreviewResponse(
                "ADVANCED", "ESSENTIAL", "DOWNGRADE", BillingCycle.MONTHLY, true, false,
                List.of("Knowledge storage exceeds limit"),
                false,
                List.of(new QuotaViolation(
                        "MAX_KB_SIZE_MB", "Knowledge storage", 950L, 100L, 850L, "MB")));

        assertThatThrownBy(() -> subService.assertPreviewEligible(ineligible))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(ex.getReason()).contains("PLAN_QUOTA_EXCEEDED", "850 MB");
                });
    }

    private PlanQuotaLimit limit(String key, Long value, boolean unlimited) {
        return PlanQuotaLimit.builder()
                .quota(QuotaDefinition.builder().quotaKey(key).build())
                .limitValue(value)
                .unlimited(unlimited)
                .build();
    }

    private AdminTenantMemberResponse member(String status) {
        return new AdminTenantMemberResponse("m", "u", "a@b.com", "Name", "AGENT", status, null);
    }
}
