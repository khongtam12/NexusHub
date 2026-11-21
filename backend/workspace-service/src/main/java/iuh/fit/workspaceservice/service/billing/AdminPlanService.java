package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.config.SubscriptionEventsConfig;
import iuh.fit.workspaceservice.dto.request.UpdateAdminPlanRequest;
import iuh.fit.workspaceservice.dto.response.AdminPlanResponse;
import iuh.fit.workspaceservice.event.SubscriptionEntitlementChangedEvent;
import iuh.fit.workspaceservice.model.billing.*;
import iuh.fit.workspaceservice.repository.billing.*;
import iuh.fit.workspaceservice.security.AdminActor;
import iuh.fit.workspaceservice.security.AdminAuditRecorder;
import iuh.fit.workspaceservice.security.TenantAdminAction;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminPlanService {

    private static final Set<String> LOCKED_FEATURES = Set.of("CORE_INBOX");
    private static final int MAX_NAME_LENGTH = 100;
    private static final int MAX_DESCRIPTION_LENGTH = 1000;

    private final SubscriptionPlanRepository planRepository;
    private final PlanVersionRepository versionRepository;
    private final PlanPriceRepository priceRepository;
    private final FeatureDefinitionRepository featureDefinitionRepository;
    private final PlanFeatureGrantRepository featureGrantRepository;
    private final QuotaDefinitionRepository quotaDefinitionRepository;
    private final PlanQuotaLimitRepository quotaLimitRepository;
    private final TenantSubscriptionRepository subscriptionRepository;
    private final AdminAuditRecorder auditRecorder;
    private final RabbitTemplate rabbitTemplate;

    @Transactional(readOnly = true)
    public List<AdminPlanResponse> listPlans() {
        List<SubscriptionPlan> plans = planRepository.findAllByOrderByTierRankAsc();
        List<AdminPlanResponse> responses = new ArrayList<>(plans.size());
        for (SubscriptionPlan plan : plans) {
            PlanVersion version = versionRepository
                    .findFirstByPlanCodeIgnoreCaseAndStatusOrderByVersionNumberDesc(
                            plan.getCode(), PlanVersionStatus.PUBLISHED)
                    .orElse(null);
            if (version != null) {
                responses.add(toResponse(plan, version));
            }
        }
        return responses;
    }

    @Transactional
    public AdminPlanResponse updatePlan(String planId, UpdateAdminPlanRequest request, AdminActor actor) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Request body is required");
        }
        String reason = request.reason() == null ? "" : request.reason().trim();
        if (reason.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Lý do thay đổi là bắt buộc");
        }

        SubscriptionPlan plan = planRepository.findById(planId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy gói dịch vụ"));

        PlanVersion version = versionRepository
                .findFirstByPlanCodeIgnoreCaseAndStatusOrderByVersionNumberDesc(
                        plan.getCode(), PlanVersionStatus.PUBLISHED)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Không tìm thấy phiên bản đang phát hành của gói"));

        AdminPlanResponse before = toResponse(plan, version);

        if (request.name() != null) {
            String trimmedName = request.name().trim();
            if (trimmedName.isBlank() || trimmedName.length() > MAX_NAME_LENGTH) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Tên gói phải từ 1 đến " + MAX_NAME_LENGTH + " ký tự");
            }
            plan.setName(trimmedName);
        }

        if (request.description() != null) {
            String trimmedDesc = request.description().trim();
            if (trimmedDesc.length() > MAX_DESCRIPTION_LENGTH) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Mô tả gói tối đa " + MAX_DESCRIPTION_LENGTH + " ký tự");
            }
            plan.setDescription(trimmedDesc);
        }

        if (request.active() != null) {
            plan.setActive(request.active());
        }
        planRepository.save(plan);

        if (request.prices() != null) {
            applyPriceUpdates(version, request.prices());
        }
        if (request.quotas() != null) {
            applyQuotaUpdates(version, request.quotas());
        }
        if (request.features() != null) {
            applyFeatureUpdates(version, request.features());
        }

        AdminPlanResponse after = toResponse(plan, version);
        auditRecorder.record(
                actor,
                TenantAdminAction.UPDATE_SUBSCRIPTION_PLAN,
                "PLAN",
                plan.getId(),
                toJson(before),
                toJson(after),
                reason);

        List<String> affectedTenants = subscriptionRepository.findTenantIdsByPlanId(plan.getId());
        publishEntitlementChangesAfterCommit(affectedTenants);

        return after;
    }

    private void applyPriceUpdates(PlanVersion version, List<UpdateAdminPlanRequest.PriceUpdate> updates) {
        for (UpdateAdminPlanRequest.PriceUpdate item : updates) {
            if (item.billingCycle() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chu kỳ thanh toán không hợp lệ");
            }
            String currency = item.currency() == null ? "VND" : item.currency().trim().toUpperCase(Locale.ROOT);
            if (currency.length() != 3) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã tiền tệ phải gồm 3 ký tự");
            }
            if (item.amountMinor() == null || item.amountMinor() < 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Giá gói không được âm");
            }
            boolean active = item.active() == null || item.active();

            PlanPrice price = priceRepository
                    .findByPlanVersionIdAndBillingCycleAndCurrencyIgnoreCase(
                            version.getId(), item.billingCycle(), currency)
                    .orElseGet(() -> PlanPrice.builder()
                            .planVersion(version)
                            .billingCycle(item.billingCycle())
                            .currency(currency)
                            .build());
            price.setAmountMinor(item.amountMinor());
            price.setActive(active);
            priceRepository.save(price);
        }
    }

    private void applyQuotaUpdates(PlanVersion version, List<UpdateAdminPlanRequest.QuotaUpdate> updates) {
        Map<String, PlanQuotaLimit> currentByKey = quotaLimitRepository.findByPlanVersionId(version.getId()).stream()
                .collect(Collectors.toMap(q -> q.getQuota().getQuotaKey(), q -> q));

        for (UpdateAdminPlanRequest.QuotaUpdate item : updates) {
            if (item.quotaKey() == null || item.quotaKey().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Quota key không hợp lệ");
            }
            QuotaDefinition definition = quotaDefinitionRepository.findByQuotaKey(item.quotaKey())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Quota không tồn tại: " + item.quotaKey()));

            boolean unlimited = Boolean.TRUE.equals(item.unlimited());
            Long limitValue = unlimited ? null : item.limitValue();
            if (!unlimited && (limitValue == null || limitValue < 0)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Hạn mức " + item.quotaKey() + " phải >= 0 hoặc chọn không giới hạn");
            }

            PlanQuotaLimit limit = currentByKey.getOrDefault(item.quotaKey(),
                    PlanQuotaLimit.builder().planVersion(version).quota(definition).build());
            limit.setUnlimited(unlimited);
            limit.setLimitValue(limitValue);
            quotaLimitRepository.save(limit);
        }
    }

    private void applyFeatureUpdates(PlanVersion version, List<UpdateAdminPlanRequest.FeatureUpdate> updates) {
        Map<String, PlanFeatureGrant> currentByKey = featureGrantRepository.findByPlanVersionId(version.getId()).stream()
                .collect(Collectors.toMap(f -> f.getFeature().getFeatureKey(), f -> f));

        for (UpdateAdminPlanRequest.FeatureUpdate item : updates) {
            if (item.featureKey() == null || item.featureKey().isBlank() || item.enabled() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dữ liệu tính năng không hợp lệ");
            }
            if (LOCKED_FEATURES.contains(item.featureKey()) && !item.enabled()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Không thể tắt tính năng lõi: " + item.featureKey());
            }
            FeatureDefinition definition = featureDefinitionRepository.findByFeatureKey(item.featureKey())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Tính năng không tồn tại: " + item.featureKey()));

            PlanFeatureGrant grant = currentByKey.getOrDefault(item.featureKey(),
                    PlanFeatureGrant.builder().planVersion(version).feature(definition).build());
            grant.setEnabled(item.enabled());
            featureGrantRepository.save(grant);
        }
    }

    private AdminPlanResponse toResponse(SubscriptionPlan plan, PlanVersion version) {
        List<AdminPlanResponse.PriceItem> prices = priceRepository
                .findByPlanVersionIdOrderByBillingCycleAscCurrencyAsc(version.getId()).stream()
                .map(p -> new AdminPlanResponse.PriceItem(
                        p.getId(), p.getBillingCycle(), p.getCurrency(), p.getAmountMinor(), p.isActive()))
                .toList();

        List<AdminPlanResponse.QuotaItem> quotas = quotaLimitRepository.findByPlanVersionId(version.getId()).stream()
                .sorted(Comparator.comparing(q -> q.getQuota().getQuotaKey()))
                .map(q -> new AdminPlanResponse.QuotaItem(
                        q.getQuota().getQuotaKey(),
                        q.getQuota().getDisplayName(),
                        q.getQuota().getUnit(),
                        q.getQuota().getOwningService(),
                        q.getLimitValue(),
                        q.isUnlimited()))
                .toList();

        List<AdminPlanResponse.FeatureItem> features = featureGrantRepository.findByPlanVersionId(version.getId()).stream()
                .sorted(Comparator.comparing(f -> f.getFeature().getDisplayName()))
                .map(f -> new AdminPlanResponse.FeatureItem(
                        f.getFeature().getFeatureKey(),
                        f.getFeature().getDisplayName(),
                        f.getFeature().getOwningService(),
                        f.isEnabled(),
                        LOCKED_FEATURES.contains(f.getFeature().getFeatureKey())))
                .toList();

        long tenantCount = subscriptionRepository.countByCurrentPlanVersion_Plan_Id(plan.getId());

        return new AdminPlanResponse(
                plan.getId(),
                plan.getCode(),
                plan.getName(),
                plan.getDescription(),
                plan.getTierRank(),
                plan.isActive(),
                version.getId(),
                version.getVersionNumber(),
                version.getEffectiveFrom(),
                tenantCount,
                prices,
                quotas,
                features);
    }

    private void publishEntitlementChangesAfterCommit(List<String> tenantIds) {
        if (tenantIds.isEmpty()) {
            return;
        }
        Runnable publish = () -> {
            Instant now = Instant.now();
            for (String tenantId : tenantIds) {
                try {
                    rabbitTemplate.convertAndSend(
                            SubscriptionEventsConfig.EXCHANGE,
                            SubscriptionEventsConfig.ENTITLEMENTS_CHANGED,
                            new SubscriptionEntitlementChangedEvent(tenantId, now));
                } catch (Exception e) {
                    log.warn("Failed to publish entitlement change event for tenantId={}: {}", tenantId, e.getMessage());
                }
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    publish.run();
                }
            });
        } else {
            publish.run();
        }
    }

    private String toJson(AdminPlanResponse snapshot) {
        String prices = snapshot.prices().stream()
                .map(p -> p.billingCycle() + ":" + p.currency() + "=" + p.amountMinor() + (p.active() ? "" : "(off)"))
                .collect(Collectors.joining(","));
        String quotas = snapshot.quotas().stream()
                .map(q -> q.quotaKey() + "=" + (q.unlimited() ? "UNLIMITED" : q.limitValue()))
                .collect(Collectors.joining(","));
        long enabledFeatures = snapshot.features().stream().filter(AdminPlanResponse.FeatureItem::enabled).count();
        return "name=" + snapshot.name()
                + ";active=" + snapshot.active()
                + ";prices=[" + prices + "]"
                + ";quotas=[" + quotas + "]"
                + ";enabledFeatures=" + enabledFeatures + "/" + snapshot.features().size();
    }
}
