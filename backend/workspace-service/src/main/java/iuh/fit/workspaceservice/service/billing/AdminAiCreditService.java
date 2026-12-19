package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.config.SubscriptionEventsConfig;
import iuh.fit.workspaceservice.dto.request.AdjustAiCreditsRequest;
import iuh.fit.workspaceservice.dto.response.AiCreditAdjustmentResponse;
import iuh.fit.workspaceservice.model.billing.TenantAiCreditAdjustment;
import iuh.fit.workspaceservice.model.billing.TenantSubscription;
import iuh.fit.workspaceservice.repository.TenantRepository;
import iuh.fit.workspaceservice.repository.billing.TenantAiCreditAdjustmentRepository;
import iuh.fit.workspaceservice.repository.billing.TenantSubscriptionRepository;
import iuh.fit.workspaceservice.security.AdminActor;
import iuh.fit.workspaceservice.security.AdminAuditRecorder;
import iuh.fit.workspaceservice.security.TenantAdminAction;
import iuh.fit.workspaceservice.service.TenantCacheEvictor;
import iuh.fit.workspaceservice.service.TenantCacheKeys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
public class AdminAiCreditService {

    private final TenantRepository tenantRepository;
    private final TenantAiCreditAdjustmentRepository adjustmentRepository;
    private final AdminAuditRecorder auditRecorder;
    private final TenantCacheEvictor cacheEvictor;
    private final ObjectProvider<RabbitTemplate> rabbitTemplateProvider;
    private final ObjectProvider<TenantSubscriptionRepository> subscriptionRepositoryProvider;

    @Autowired
    public AdminAiCreditService(
            TenantRepository tenantRepository,
            TenantAiCreditAdjustmentRepository adjustmentRepository,
            AdminAuditRecorder auditRecorder,
            TenantCacheEvictor cacheEvictor,
            ObjectProvider<RabbitTemplate> rabbitTemplateProvider,
            ObjectProvider<TenantSubscriptionRepository> subscriptionRepositoryProvider) {
        this.tenantRepository = tenantRepository;
        this.adjustmentRepository = adjustmentRepository;
        this.auditRecorder = auditRecorder;
        this.cacheEvictor = cacheEvictor;
        this.rabbitTemplateProvider = rabbitTemplateProvider;
        this.subscriptionRepositoryProvider = subscriptionRepositoryProvider;
    }

    public AdminAiCreditService(
            TenantRepository tenantRepository,
            TenantAiCreditAdjustmentRepository adjustmentRepository,
            AdminAuditRecorder auditRecorder,
            TenantCacheEvictor cacheEvictor,
            ObjectProvider<RabbitTemplate> rabbitTemplateProvider) {
        this(tenantRepository, adjustmentRepository, auditRecorder, cacheEvictor, rabbitTemplateProvider, null);
    }

    @Transactional
    public AiCreditAdjustmentResponse adjustAiCredits(
            String tenantId,
            AdjustAiCreditsRequest request,
            AdminActor actor) {
        if (actor == null || !actor.isSuperAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "SUPER_ADMIN role is required");
        }
        if (request == null || request.reason() == null || request.reason().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "reason is required");
        }
        if (request.creditsDelta() == null || request.creditsDelta() == 0L) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "creditsDelta must be non-zero");
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (request.expiresAt() != null && !request.expiresAt().isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "expiresAt must be in the future");
        }
        if (!tenantRepository.existsById(tenantId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Tenant not found");
        }

        LocalDateTime effectiveExpiresAt = request.expiresAt();
        LocalDateTime billingPeriodStart = null;
        if (subscriptionRepositoryProvider != null) {
            TenantSubscriptionRepository subRepo = subscriptionRepositoryProvider.getIfAvailable();
            if (subRepo != null) {
                TenantSubscription activeSub = subRepo.findByTenantId(tenantId).orElse(null);
                if (activeSub != null) {
                    billingPeriodStart = activeSub.getCurrentPeriodStart();
                    if (effectiveExpiresAt == null
                            && activeSub.getCurrentPeriodEnd() != null
                            && activeSub.getCurrentPeriodEnd().isAfter(now)) {
                        effectiveExpiresAt = activeSub.getCurrentPeriodEnd();
                    }
                }
            }
        }

        long beforeTotal = adjustmentRepository.sumActiveDeltaForPeriodOrAll(tenantId, billingPeriodStart, now);
        TenantAiCreditAdjustment saved = adjustmentRepository.save(TenantAiCreditAdjustment.builder()
                .id(UUID.randomUUID().toString())
                .tenantId(tenantId)
                .creditsDelta(request.creditsDelta())
                .reason(request.reason().trim())
                .expiresAt(effectiveExpiresAt)
                .billingPeriodStart(billingPeriodStart)
                .actorUserId(actor.userId())
                .createdAt(now)
                .build());
        long afterTotal = beforeTotal + saved.getCreditsDelta();

        String valueBefore = "aiCreditsDelta=" + beforeTotal;
        String valueAfter = "aiCreditsDelta=" + afterTotal
                + ",appliedDelta=" + saved.getCreditsDelta()
                + (saved.getExpiresAt() != null ? ",expiresAt=" + saved.getExpiresAt() : "");
        auditRecorder.record(
                actor,
                TenantAdminAction.UPDATE_TENANT_QUOTA,
                tenantId,
                valueBefore,
                valueAfter,
                saved.getReason());

        cacheEvictor.evictAfterCommit(TenantCacheKeys.CONFIG_PREFIX + tenantId);
        publishEntitlementsChangedAfterCommit(tenantId);

        return new AiCreditAdjustmentResponse(
                saved.getId(),
                saved.getTenantId(),
                saved.getCreditsDelta(),
                afterTotal,
                saved.getExpiresAt(),
                saved.getReason(),
                saved.getActorUserId(),
                saved.getCreatedAt());
    }

    private void publishEntitlementsChangedAfterCommit(String tenantId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            publishEntitlementsChanged(tenantId);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                publishEntitlementsChanged(tenantId);
            }
        });
    }

    private void publishEntitlementsChanged(String tenantId) {
        RabbitTemplate rabbitTemplate = rabbitTemplateProvider.getIfAvailable();
        if (rabbitTemplate == null) {
            return;
        }
        try {
            rabbitTemplate.convertAndSend(
                    SubscriptionEventsConfig.EXCHANGE,
                    SubscriptionEventsConfig.ENTITLEMENTS_CHANGED,
                    Map.of("tenantId", tenantId, "reason", "AI_CREDITS_ADJUSTED"));
        } catch (RuntimeException exc) {
            log.warn("Could not publish entitlements changed event for tenantId={}: {}", tenantId, exc.getMessage());
        }
    }
}

