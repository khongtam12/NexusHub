package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.config.SubscriptionEventsConfig;
import iuh.fit.workspaceservice.dto.request.CreateAiCreditTopupOrderRequest;
import iuh.fit.workspaceservice.dto.response.AiCreditTopupConfigResponse;
import iuh.fit.workspaceservice.dto.response.AiCreditTopupGrantResponse;
import iuh.fit.workspaceservice.dto.response.AiCreditTopupOrderResponse;
import iuh.fit.workspaceservice.model.billing.*;
import iuh.fit.workspaceservice.repository.billing.AiCreditTopupOrderRepository;
import iuh.fit.workspaceservice.repository.billing.AiCreditTopupPaymentTransactionRepository;
import iuh.fit.workspaceservice.repository.billing.AiCreditTopupPricingRepository;
import iuh.fit.workspaceservice.repository.billing.TenantAiCreditTopupGrantRepository;
import iuh.fit.workspaceservice.repository.billing.TenantSubscriptionRepository;
import iuh.fit.workspaceservice.service.TenantCacheEvictor;
import iuh.fit.workspaceservice.service.TenantCacheKeys;
import iuh.fit.workspaceservice.service.billing.payment.CheckoutCommand;
import iuh.fit.workspaceservice.service.billing.payment.CheckoutResult;
import iuh.fit.workspaceservice.service.billing.payment.PaymentProviderRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
public class AiCreditTopupService {

    public static final long UNIT_PRICE_PER_1K_VND = 50_000L;
    public static final long MIN_CREDITS = 1_000L;
    public static final long MAX_CREDITS = 500_000L;
    public static final long STEP_CREDITS = 1_000L;
    public static final long MICRO_CREDITS_PER_CREDIT = 1_000_000L;
    public static final long PAYMENT_TTL_MINUTES = 15L;
    public static final long MIN_REMAINING_PERIOD_MINUTES = 15L;
    public static final List<Long> PRESETS = List.of(1_000L, 5_000L, 20_000L, 50_000L);

    private static final DateTimeFormatter ORDER_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final AiCreditTopupOrderRepository orderRepository;
    private final AiCreditTopupPaymentTransactionRepository transactionRepository;
    private final TenantAiCreditTopupGrantRepository grantRepository;
    private final TenantSubscriptionRepository subscriptionRepository;
    private final SubscriptionService subscriptionService;
    private final PaymentProviderRegistry providerRegistry;
    private final TenantCacheEvictor cacheEvictor;
    private final ObjectProvider<RabbitTemplate> rabbitTemplateProvider;
    private final ObjectProvider<AiCreditTopupPricingRepository> pricingRepositoryProvider;

    @Value("${billing.payment.provider:MOCK}")
    private PaymentProviderType configuredProvider = PaymentProviderType.MOCK;

    @Value("${billing.payment.mock-confirm-enabled:false}")
    private boolean mockConfirmEnabled = false;

    @Autowired
    public AiCreditTopupService(
            AiCreditTopupOrderRepository orderRepository,
            AiCreditTopupPaymentTransactionRepository transactionRepository,
            TenantAiCreditTopupGrantRepository grantRepository,
            TenantSubscriptionRepository subscriptionRepository,
            SubscriptionService subscriptionService,
            PaymentProviderRegistry providerRegistry,
            TenantCacheEvictor cacheEvictor,
            ObjectProvider<RabbitTemplate> rabbitTemplateProvider,
            ObjectProvider<AiCreditTopupPricingRepository> pricingRepositoryProvider) {
        this.orderRepository = orderRepository;
        this.transactionRepository = transactionRepository;
        this.grantRepository = grantRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.subscriptionService = subscriptionService;
        this.providerRegistry = providerRegistry;
        this.cacheEvictor = cacheEvictor;
        this.rabbitTemplateProvider = rabbitTemplateProvider;
        this.pricingRepositoryProvider = pricingRepositoryProvider;
    }

    public AiCreditTopupService(
            AiCreditTopupOrderRepository orderRepository,
            AiCreditTopupPaymentTransactionRepository transactionRepository,
            TenantAiCreditTopupGrantRepository grantRepository,
            TenantSubscriptionRepository subscriptionRepository,
            SubscriptionService subscriptionService,
            PaymentProviderRegistry providerRegistry,
            TenantCacheEvictor cacheEvictor,
            ObjectProvider<RabbitTemplate> rabbitTemplateProvider) {
        this(orderRepository, transactionRepository, grantRepository, subscriptionRepository,
                subscriptionService, providerRegistry, cacheEvictor, rabbitTemplateProvider, null);
    }

    @Transactional(readOnly = true)
    public AiCreditTopupConfigResponse getConfig(String tenantId) {
        TenantSubscription subscription = subscriptionRepository.findByTenantId(tenantId).orElse(null);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        Eligibility eligibility = evaluateEligibility(subscription, now);
        EffectivePricing pricing = resolvePricing();
        PaymentProviderType provider = configuredProvider == null ? PaymentProviderType.MOCK : configuredProvider;
        boolean canMockConfirm = provider == PaymentProviderType.MOCK || mockConfirmEnabled;

        List<Long> validPresets = PRESETS.stream()
                .filter(p -> p >= pricing.minCredits()
                        && p <= pricing.maxCredits()
                        && p % pricing.stepCredits() == 0L)
                .toList();

        return new AiCreditTopupConfigResponse(
                pricing.unitPricePer1kVnd(),
                pricing.minCredits(),
                pricing.maxCredits(),
                pricing.stepCredits(),
                validPresets,
                pricing.currency(),
                subscription != null ? subscription.getCurrentPeriodStart() : null,
                subscription != null ? subscription.getCurrentPeriodEnd() : null,
                eligibility.eligible(),
                eligibility.reason(),
                provider.name(),
                canMockConfirm
        );
    }

    @Transactional
    public AiCreditTopupOrderResponse createOrder(
            String tenantId,
            String userId,
            CreateAiCreditTopupOrderRequest request) {
        EffectivePricing pricing = resolvePricing();
        validateCreateRequest(request, pricing);
        String key = request.idempotencyKey().trim();
        long creditsAmount = request.creditsAmount();

        AiCreditTopupOrderResponse existingBeforeLock = resolveExistingOrder(tenantId, key, creditsAmount);
        if (existingBeforeLock != null) {
            return existingBeforeLock;
        }

        subscriptionService.ensureSubscription(tenantId);
        TenantSubscription subscription = subscriptionRepository.findByTenantIdForUpdate(tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "SUBSCRIPTION_NOT_FOUND"));

        // Re-check idempotency after acquiring the per-tenant subscription lock so concurrent
        // requests with the same key never invoke the payment provider twice.
        AiCreditTopupOrderResponse existingAfterLock = resolveExistingOrder(tenantId, key, creditsAmount);
        if (existingAfterLock != null) {
            return existingAfterLock;
        }

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        Eligibility eligibility = evaluateEligibility(subscription, now);
        if (!eligibility.eligible()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, eligibility.reason());
        }

        long amountVnd = computeAmountVnd(creditsAmount, pricing.unitPricePer1kVnd());
        LocalDateTime periodStart = subscription.getCurrentPeriodStart();
        LocalDateTime periodEnd = subscription.getCurrentPeriodEnd();
        LocalDateTime paymentExpiresAt = now.plusMinutes(PAYMENT_TTL_MINUTES);
        if (paymentExpiresAt.isAfter(periodEnd)) {
            paymentExpiresAt = periodEnd;
        }

        PaymentProviderType provider = configuredProvider == null ? PaymentProviderType.MOCK : configuredProvider;
        String orderId = UUID.randomUUID().toString();
        String orderNumber = generateOrderNumber(now);

        CheckoutResult checkout = providerRegistry.require(provider).createCheckout(
                new CheckoutCommand(orderId, orderNumber, amountVnd, pricing.currency(), 1));

        AiCreditTopupOrder order = AiCreditTopupOrder.builder()
                .id(orderId)
                .orderNumber(orderNumber)
                .tenantId(tenantId)
                .creditsAmount(creditsAmount)
                .unitPricePer1kVndSnapshot(pricing.unitPricePer1kVnd())
                .amountVnd(amountVnd)
                .currency(pricing.currency())
                .billingPeriodStart(periodStart)
                .grantExpiresAtSnapshot(periodEnd)
                .status(TopupOrderStatus.PENDING)
                .paymentProvider(provider)
                .providerPaymentRef(checkout.providerCheckoutId())
                .checkoutUrl(checkout.checkoutUrl())
                .qrUrl(checkout.qrUrl())
                .paymentContent(checkout.paymentContent() != null ? checkout.paymentContent() : orderNumber)
                .bankPublicId(checkout.bankPublicId())
                .providerSandbox(checkout.sandbox())
                .paymentExpiresAt(paymentExpiresAt)
                .idempotencyKey(key)
                .requestedByUserId(userId == null || userId.isBlank() ? "system" : userId)
                .createdAt(now)
                .updatedAt(now)
                .build();

        try {
            AiCreditTopupOrder saved = orderRepository.save(order);
            orderRepository.flush();
            return toOrderResponse(saved);
        } catch (DataIntegrityViolationException duplicateKey) {
            AiCreditTopupOrderResponse raced = resolveExistingOrder(tenantId, key, creditsAmount);
            if (raced != null) {
                return raced;
            }
            throw duplicateKey;
        }
    }

    private AiCreditTopupOrderResponse resolveExistingOrder(String tenantId, String key, long creditsAmount) {
        AiCreditTopupOrder existing = orderRepository.findByTenantIdAndIdempotencyKey(tenantId, key).orElse(null);
        if (existing == null) {
            return null;
        }
        if (existing.getCreditsAmount() != creditsAmount) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "IDEMPOTENCY_CONFLICT: idempotencyKey was already used with a different creditsAmount");
        }
        return toOrderResponse(existing);
    }

    @Transactional
    public AiCreditTopupOrderResponse getOrder(String tenantId, String orderId) {
        AiCreditTopupOrder order = orderRepository.findByIdAndTenantId(orderId, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "TOPUP_ORDER_NOT_FOUND"));
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (order.getStatus() == TopupOrderStatus.PENDING && !order.getPaymentExpiresAt().isAfter(now)) {
            order.setStatus(TopupOrderStatus.EXPIRED);
            order = orderRepository.save(order);
        }
        return toOrderResponse(order);
    }

    @Transactional(readOnly = true)
    public List<AiCreditTopupOrderResponse> listOrders(String tenantId) {
        return orderRepository.findTop20ByTenantIdOrderByCreatedAtDesc(tenantId)
                .stream()
                .map(this::toOrderResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AiCreditTopupGrantResponse> listGrants(String tenantId) {
        return grantRepository.findTop20ByTenantIdOrderByCreatedAtDesc(tenantId)
                .stream()
                .map(this::toGrantResponse)
                .toList();
    }

    @Transactional
    public AiCreditTopupOrderResponse mockPayOrder(String tenantId, String orderId) {
        PaymentProviderType provider = configuredProvider == null ? PaymentProviderType.MOCK : configuredProvider;
        if (provider != PaymentProviderType.MOCK && !mockConfirmEnabled) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "MOCK_PAYMENT_DISABLED: Mock payment confirmation is disabled in this environment");
        }

        AiCreditTopupOrder order = orderRepository.findByIdAndTenantIdForUpdate(orderId, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "TOPUP_ORDER_NOT_FOUND"));

        if (order.getStatus() == TopupOrderStatus.PAID) {
            return toOrderResponse(order);
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (order.getStatus() != TopupOrderStatus.PENDING
                || !order.getPaymentExpiresAt().isAfter(now)
                || !order.getGrantExpiresAtSnapshot().isAfter(now)) {
            if (order.getStatus() == TopupOrderStatus.PENDING) {
                order.setStatus(TopupOrderStatus.EXPIRED);
                orderRepository.save(order);
            }
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "TOPUP_ORDER_NOT_PAYABLE: Order is expired or no longer pending");
        }

        String mockTxId = "mock-tx-" + UUID.randomUUID();
        settlePaidOrder(order, order.getPaymentProvider(), mockTxId, mockTxId, order.getAmountVnd(), null, now);
        return toOrderResponse(order);
    }

    public TenantAiCreditTopupGrant settlePaidOrder(
            AiCreditTopupOrder order,
            PaymentProviderType provider,
            String providerTransactionId,
            String providerEventId,
            long amountVnd,
            String rawPayload,
            LocalDateTime now) {
        order.setStatus(TopupOrderStatus.PAID);
        order.setPaidAt(now);
        order.setReviewReason(null);
        orderRepository.save(order);

        transactionRepository.save(AiCreditTopupPaymentTransaction.builder()
                .id(UUID.randomUUID().toString())
                .topupOrderId(order.getId())
                .tenantId(order.getTenantId())
                .provider(provider)
                .providerTransactionId(providerTransactionId)
                .providerEventId(providerEventId)
                .amountVnd(amountVnd)
                .currency(order.getCurrency())
                .status(TopupPaymentTransactionStatus.SUCCEEDED)
                .rawPayload(rawPayload)
                .receivedAt(now)
                .build());

        TenantAiCreditTopupGrant grant = grantRepository.findByTopupOrderId(order.getId())
                .orElseGet(() -> grantRepository.save(TenantAiCreditTopupGrant.builder()
                        .id(UUID.randomUUID().toString())
                        .tenantId(order.getTenantId())
                        .topupOrderId(order.getId())
                        .billingPeriodStart(order.getBillingPeriodStart())
                        .grantedMicroCredits(Math.multiplyExact(order.getCreditsAmount(), MICRO_CREDITS_PER_CREDIT))
                        .expiresAt(order.getGrantExpiresAtSnapshot())
                        .status(TopupGrantStatus.ACTIVE)
                        .createdAt(now)
                        .build()));

        evictAndNotifyAfterCommit(order.getTenantId());
        return grant;
    }

    public void evictAndNotifyAfterCommit(String tenantId) {
        if (cacheEvictor != null) {
            cacheEvictor.evictAfterCommit(TenantCacheKeys.CONFIG_PREFIX + tenantId);
        }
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
        if (rabbitTemplateProvider == null) {
            return;
        }
        RabbitTemplate rabbitTemplate = rabbitTemplateProvider.getIfAvailable();
        if (rabbitTemplate == null) {
            return;
        }
        try {
            rabbitTemplate.convertAndSend(
                    SubscriptionEventsConfig.EXCHANGE,
                    SubscriptionEventsConfig.ENTITLEMENTS_CHANGED,
                    Map.of("tenantId", tenantId, "reason", "AI_CREDITS_TOPUP_GRANTED"));
        } catch (RuntimeException exc) {
            log.warn("Could not publish entitlements changed event after topup for tenantId={}: {}",
                    tenantId, exc.getMessage());
        }
    }

    public static long computeAmountVnd(long creditsAmount) {
        return computeAmountVnd(creditsAmount, UNIT_PRICE_PER_1K_VND);
    }

    public static long computeAmountVnd(long creditsAmount, long unitPricePer1kVnd) {
        return Math.multiplyExact(creditsAmount, unitPricePer1kVnd) / 1_000L;
    }

    private EffectivePricing resolvePricing() {
        if (pricingRepositoryProvider != null) {
            AiCreditTopupPricingRepository repo = pricingRepositoryProvider.getIfAvailable();
            if (repo != null) {
                AiCreditTopupPricing row = repo.findById(AiCreditTopupPricing.DEFAULT_ID).orElse(null);
                if (row != null) {
                    return new EffectivePricing(
                            row.getUnitPricePer1kVnd(),
                            row.getMinCredits(),
                            row.getMaxCredits(),
                            row.getStepCredits(),
                            row.getCurrency() == null || row.getCurrency().isBlank() ? "VND" : row.getCurrency());
                }
            }
        }
        return new EffectivePricing(UNIT_PRICE_PER_1K_VND, MIN_CREDITS, MAX_CREDITS, STEP_CREDITS, "VND");
    }

    private void validateCreateRequest(CreateAiCreditTopupOrderRequest request, EffectivePricing pricing) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Request body is required");
        }
        if (request.idempotencyKey() == null || request.idempotencyKey().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "idempotencyKey is required");
        }
        if (request.idempotencyKey().trim().length() > 128) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "idempotencyKey exceeds 128 characters");
        }
        Long credits = request.creditsAmount();
        if (credits == null || credits < pricing.minCredits() || credits > pricing.maxCredits()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "creditsAmount must be between " + pricing.minCredits() + " and " + pricing.maxCredits());
        }
        if (credits % pricing.stepCredits() != 0L) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "creditsAmount must be a multiple of " + pricing.stepCredits());
        }
    }

    private Eligibility evaluateEligibility(TenantSubscription subscription, LocalDateTime now) {
        if (subscription == null) {
            return new Eligibility(false, "SUBSCRIPTION_NOT_FOUND");
        }
        SubscriptionStatus status = subscription.getStatus();
        if (status != SubscriptionStatus.ACTIVE && status != SubscriptionStatus.TRIAL) {
            return new Eligibility(false, "SUBSCRIPTION_NOT_ACTIVE");
        }
        if (subscription.getCurrentPeriodStart() == null || subscription.getCurrentPeriodEnd() == null) {
            return new Eligibility(false, "BILLING_PERIOD_UNAVAILABLE");
        }
        if (!subscription.getCurrentPeriodEnd().isAfter(now.plusMinutes(MIN_REMAINING_PERIOD_MINUTES))) {
            return new Eligibility(false, "BILLING_PERIOD_ENDING_SOON");
        }
        return new Eligibility(true, null);
    }

    private String generateOrderNumber(LocalDateTime now) {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
        return "TOP-" + ORDER_DATE.format(now) + "-" + suffix;
    }

    private AiCreditTopupOrderResponse toOrderResponse(AiCreditTopupOrder o) {
        return new AiCreditTopupOrderResponse(
                o.getId(),
                o.getOrderNumber(),
                o.getTenantId(),
                o.getCreditsAmount(),
                o.getUnitPricePer1kVndSnapshot(),
                o.getAmountVnd(),
                o.getCurrency(),
                o.getBillingPeriodStart(),
                o.getGrantExpiresAtSnapshot(),
                o.getStatus(),
                o.getPaymentProvider(),
                o.getProviderPaymentRef(),
                o.getCheckoutUrl(),
                o.getQrUrl(),
                o.getPaymentContent(),
                o.getBankPublicId(),
                o.isProviderSandbox(),
                o.getPaymentExpiresAt(),
                o.getPaidAt(),
                o.getCanceledAt(),
                o.getReviewReason(),
                o.getCreatedAt()
        );
    }

    private AiCreditTopupGrantResponse toGrantResponse(TenantAiCreditTopupGrant g) {
        return new AiCreditTopupGrantResponse(
                g.getId(),
                g.getTopupOrderId(),
                g.getBillingPeriodStart(),
                g.getGrantedMicroCredits(),
                g.getGrantedMicroCredits() / MICRO_CREDITS_PER_CREDIT,
                g.getExpiresAt(),
                g.getStatus(),
                g.getCreatedAt()
        );
    }

    private record Eligibility(boolean eligible, String reason) {
    }

    private record EffectivePricing(
            long unitPricePer1kVnd,
            long minCredits,
            long maxCredits,
            long stepCredits,
            String currency) {
    }
}

