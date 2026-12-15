package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.dto.response.PlanCatalogResponse;
import iuh.fit.workspaceservice.model.billing.PlanVersion;
import iuh.fit.workspaceservice.model.billing.PlanVersionStatus;
import iuh.fit.workspaceservice.repository.billing.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PlanCatalogService {
    private final SubscriptionPlanRepository planRepository;
    private final PlanVersionRepository versionRepository;
    private final PlanPriceRepository priceRepository;
    private final PlanFeatureGrantRepository featureGrantRepository;
    private final PlanQuotaLimitRepository quotaLimitRepository;

    @Transactional(readOnly = true)
    public List<PlanCatalogResponse> listPublishedPlans() {
        List<PlanCatalogResponse> result = new ArrayList<>();
        planRepository.findByActiveTrueOrderByTierRankAsc().forEach(plan ->
                versionRepository.findFirstByPlanCodeIgnoreCaseAndStatusOrderByVersionNumberDesc(
                                plan.getCode(), PlanVersionStatus.PUBLISHED)
                        .ifPresent(version -> result.add(toResponse(version))));
        return result;
    }

    private PlanCatalogResponse toResponse(PlanVersion version) {
        var prices = priceRepository.findByPlanVersionIdAndActiveTrueOrderByBillingCycleAsc(version.getId())
                .stream().map(price -> {
                    PlanPriceCalculator.PriceBreakdown breakdown = PlanPriceCalculator.calculate(price);
                    return new PlanCatalogResponse.Price(
                            price.getBillingCycle(),
                            price.getCurrency(),
                            breakdown.subtotalMinor(),
                            breakdown.discountPercent(),
                            breakdown.taxPercent(),
                            breakdown.discountMinor(),
                            breakdown.taxMinor(),
                            breakdown.totalMinor());
                }).toList();

        var features = new LinkedHashMap<String, Boolean>();
        featureGrantRepository.findByPlanVersionId(version.getId())
                .forEach(grant -> features.put(grant.getFeature().getFeatureKey(), grant.isEnabled()));

        var quotas = new LinkedHashMap<String, PlanCatalogResponse.Quota>();
        quotaLimitRepository.findByPlanVersionId(version.getId()).forEach(limit ->
                quotas.put(limit.getQuota().getQuotaKey(), new PlanCatalogResponse.Quota(
                        limit.getLimitValue(), limit.isUnlimited(), limit.getQuota().getUnit())));

        return new PlanCatalogResponse(version.getPlan().getCode(), version.getPlan().getName(),
                version.getPlan().getDescription(), version.getPlan().getTierRank(), version.getVersionNumber(),
                !prices.isEmpty(), prices, features, quotas);
    }
}
