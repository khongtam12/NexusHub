package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.model.billing.TenantSubscription;
import iuh.fit.workspaceservice.repository.billing.PlanFeatureGrantRepository;
import iuh.fit.workspaceservice.repository.billing.PlanQuotaLimitRepository;
import iuh.fit.workspaceservice.repository.billing.TenantSubscriptionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;

@Service
@RequiredArgsConstructor
public class EntitlementService {
    private final TenantSubscriptionRepository subscriptionRepository;
    private final PlanFeatureGrantRepository featureGrantRepository;
    private final PlanQuotaLimitRepository quotaLimitRepository;

    @Transactional(readOnly = true)
    public ResolvedEntitlements resolve(String tenantId) {
        TenantSubscription subscription = subscriptionRepository.findByTenantId(tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "SUBSCRIPTION_NOT_FOUND: Workspace has no subscription"));
        var version = subscription.getCurrentPlanVersion();

        var features = new LinkedHashMap<String, Boolean>();
        featureGrantRepository.findByPlanVersionId(version.getId())
                .forEach(grant -> features.put(grant.getFeature().getFeatureKey(), grant.isEnabled()));

        var quotas = new LinkedHashMap<String, ResolvedEntitlements.QuotaValue>();
        quotaLimitRepository.findByPlanVersionId(version.getId())
                .forEach(limit -> quotas.put(limit.getQuota().getQuotaKey(),
                        new ResolvedEntitlements.QuotaValue(limit.getLimitValue(), limit.isUnlimited())));

        return new ResolvedEntitlements(version.getPlan().getCode(), version.getVersionNumber(), features, quotas);
    }

    @Transactional(readOnly = true)
    public boolean hasFeature(String tenantId, String featureKey) {
        return Boolean.TRUE.equals(resolve(tenantId).features().get(featureKey));
    }
}
