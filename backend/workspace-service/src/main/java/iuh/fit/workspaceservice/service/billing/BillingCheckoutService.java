package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.client.MembershipClient;
import iuh.fit.workspaceservice.dto.request.CreateBillingOrderRequest;
import iuh.fit.workspaceservice.dto.request.SubscriptionChangePreviewRequest;
import iuh.fit.workspaceservice.dto.response.BillingOrderResponse;
import iuh.fit.workspaceservice.dto.response.PaymentAttemptResponse;
import iuh.fit.workspaceservice.dto.response.SubscriptionChangePreviewResponse;
import iuh.fit.workspaceservice.model.billing.*;
import iuh.fit.workspaceservice.repository.billing.*;
import iuh.fit.workspaceservice.service.billing.payment.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class BillingCheckoutService {
        private static final DateTimeFormatter ORDER_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

        private final BillingOrderRepository orderRepository;
        private final PaymentTransactionRepository transactionRepository;
        private final PlanVersionRepository planVersionRepository;
        private final PlanPriceRepository planPriceRepository;
        private final TenantSubscriptionRepository tenantSubscriptionRepository;
        private final SubscriptionService subscriptionService;
        private final MembershipClient membershipClient;
        private final PaymentProviderRegistry providerRegistry;
        private final BillingPaymentSettlementService settlementService;

        @Value("${billing.payment.provider:MOCK}")
        private PaymentProviderType configuredProvider;

        @Value("${billing.payment.mock-confirm-enabled:false}")
        private boolean mockConfirmEnabled;

        @Transactional
        public BillingOrderResponse createOrder(String tenantId, String userId, CreateBillingOrderRequest request) {
                validateCreateRequest(request);
                String key = request.idempotencyKey().trim();
                return orderRepository.findByTenantIdAndIdempotencyKey(tenantId, key)
                                .map(this::toResponse)
                                .orElseGet(() -> createNewOrder(tenantId, userId, request, key));
        }

        private BillingOrderResponse createNewOrder(
                        String tenantId, String userId, CreateBillingOrderRequest request, String idempotencyKey) {
                subscriptionService.ensureSubscription(tenantId);
                TenantSubscription subscription = tenantSubscriptionRepository.findByTenantIdForUpdate(tenantId)
                                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                                                "SUBSCRIPTION_NOT_FOUND"));
                BillingOrderResponse reusable = reconcileOpenOrder(tenantId, request);
                if (reusable != null)
                        return reusable;
                SubscriptionChangePreviewRequest previewRequest = new SubscriptionChangePreviewRequest(
                                request.targetPlanCode(), request.billingCycle(), request.renewEarly(),
                                request.applyImmediately());
                SubscriptionChangePreviewResponse preview = subscriptionService.previewChange(tenantId, previewRequest);
                subscriptionService.assertPreviewEligible(preview);
                PlanVersion target = planVersionRepository
                                .findFirstByPlanCodeIgnoreCaseAndStatusOrderByVersionNumberDesc(
                                                request.targetPlanCode().trim(), PlanVersionStatus.PUBLISHED)
                                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "PLAN_NOT_FOUND"));
                String currency = request.currency() == null || request.currency().isBlank()
                                ? "VND"
                                : request.currency().trim().toUpperCase(Locale.ROOT);
                PlanPrice price = planPriceRepository
                                .findByPlanVersionIdAndBillingCycleAndCurrencyIgnoreCaseAndActiveTrue(
                                                target.getId(), preview.billingCycle(), currency)
                                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                                                "PLAN_PRICE_NOT_CONFIGURED: No active price for the selected billing cycle and currency"));

                PlanPriceCalculator.PriceBreakdown breakdown = PlanPriceCalculator.calculate(price);
                if (breakdown.totalMinor() <= 0) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT,
                                        "PLAN_PRICE_NOT_CONFIGURED: Configured plan total must be greater than zero");
                }
                if (request.expectedTotalMinor() != null
                                && !request.expectedTotalMinor().equals(breakdown.totalMinor())) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT,
                                        "PRICE_CHANGED: Plan pricing has changed since you opened review. Please review the updated total before paying.");
                }

                LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
                BillingOrder order = orderRepository.save(BillingOrder.builder()
                                .tenant(subscription.getTenant())
                                .tenantSubscription(subscription)
                                .targetPlanVersion(target)
                                .planPrice(price)
                                .orderNumber(newOrderNumber(now))
                                .type(mapOrderType(preview.action()))
                                .status(BillingOrderStatus.PENDING_PAYMENT)
                                .billingCycle(preview.billingCycle())
                                .subtotalMinor(breakdown.subtotalMinor())
                                .discountMinor(breakdown.discountMinor())
                                .taxMinor(breakdown.taxMinor())
                                .totalMinor(breakdown.totalMinor())
                                .currency(currency)
                                .planCodeSnapshot(target.getPlan().getCode())
                                .planNameSnapshot(target.getPlan().getName())
                                .planVersionSnapshot(target.getVersionNumber())
                                .priceSnapshotMinor(price.getAmountMinor())
                                .idempotencyKey(idempotencyKey)
                                .requestedByUserId(userId)
                                .requestedByAgentId(resolveAgentId(tenantId, userId))
                                .renewEarly(request.renewEarly())
                                .applyImmediately(request.applyImmediately())
                                .expiresAt(now.plusMinutes(30))
                                .build());

                PaymentProvider provider = providerRegistry.require(configuredProvider);
                PaymentTransaction payment = PaymentTransaction.builder()
                                .billingOrder(order)
                                .provider(provider.type())
                                .status(PaymentTransactionStatus.CREATED)
                                .attemptNumber(1)
                                .amountMinor(order.getTotalMinor())
                                .currency(order.getCurrency())
                                .build();
                transactionRepository.save(payment);

                CheckoutResult checkout = provider.createCheckout(new CheckoutCommand(
                                order.getId(), order.getOrderNumber(), order.getTotalMinor(), order.getCurrency(), 1));
                payment.setProviderCheckoutId(checkout.providerCheckoutId());
                payment.setProviderTransactionId(checkout.providerTransactionId());
                payment.setCheckoutUrl(checkout.checkoutUrl());
                payment.setQrUrl(checkout.qrUrl());
                payment.setPaymentContent(checkout.paymentContent());
                payment.setBankPublicId(checkout.bankPublicId());
                payment.setProviderSandbox(checkout.sandbox());
                payment.setStatus(PaymentTransactionStatus.PENDING);
                transactionRepository.save(payment);

                return toResponse(order, payment);
        }

        @Transactional(readOnly = true)
        public List<BillingOrderResponse> listOrders(String tenantId) {
                return orderRepository.findTop50ByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                                .map(this::toResponse)
                                .toList();
        }

        @Transactional(readOnly = true)
        public BillingOrderResponse getOrder(String tenantId, String orderId) {
                return toResponse(requireTenantOrder(tenantId, orderId));
        }

        @Transactional
        public BillingOrderResponse retry(String tenantId, String orderId) {
                requireNoUnfulfilledPaidReviewOrder(tenantId);
                BillingOrder order = requireTenantOrder(tenantId, orderId);
                if (order.getStatus() != BillingOrderStatus.EXPIRED
                                && order.getStatus() != BillingOrderStatus.PAYMENT_FAILED) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT,
                                        "ORDER_CANNOT_BE_RETRIED: Only expired or failed orders can be retried");
                }

                PaymentTransaction previous = transactionRepository
                                .findFirstByBillingOrderIdOrderByAttemptNumberDesc(orderId).orElse(null);
                int attempt = previous == null ? 1 : previous.getAttemptNumber() + 1;
                PaymentProvider provider = providerRegistry.require(configuredProvider);
                PaymentTransaction payment = transactionRepository.save(PaymentTransaction.builder()
                                .billingOrder(order).provider(provider.type()).status(PaymentTransactionStatus.CREATED)
                                .attemptNumber(attempt).amountMinor(order.getTotalMinor()).currency(order.getCurrency())
                                .build());
                CheckoutResult checkout = provider.createCheckout(new CheckoutCommand(
                                order.getId(), order.getOrderNumber(), order.getTotalMinor(), order.getCurrency(),
                                attempt));
                payment.setProviderCheckoutId(checkout.providerCheckoutId());
                payment.setProviderTransactionId(checkout.providerTransactionId());
                payment.setCheckoutUrl(checkout.checkoutUrl());
                payment.setQrUrl(checkout.qrUrl());
                payment.setPaymentContent(checkout.paymentContent());
                payment.setBankPublicId(checkout.bankPublicId());
                payment.setProviderSandbox(checkout.sandbox());
                payment.setStatus(PaymentTransactionStatus.PENDING);
                transactionRepository.save(payment);
                order.setStatus(BillingOrderStatus.PENDING_PAYMENT);
                order.setExpiresAt(LocalDateTime.now(ZoneOffset.UTC).plusMinutes(30));
                orderRepository.save(order);
                return toResponse(order, payment);
        }

        @Transactional
        public BillingOrderResponse cancel(String tenantId, String orderId) {
                BillingOrder order = orderRepository.findByIdForUpdate(orderId)
                                .filter(candidate -> tenantId.equals(candidate.getTenant().getId()))
                                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                                                "ORDER_NOT_FOUND"));
                if (order.getStatus() == BillingOrderStatus.CANCELED) {
                        return toResponse(order);
                }
                if (order.getStatus() != BillingOrderStatus.PENDING_PAYMENT
                                && order.getStatus() != BillingOrderStatus.PAYMENT_FAILED) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT,
                                        "ORDER_CANNOT_BE_CANCELED: Only unpaid orders can be canceled");
                }

                LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
                order.setStatus(BillingOrderStatus.CANCELED);
                order.setCanceledAt(now);
                PaymentTransaction latest = transactionRepository
                                .findFirstByBillingOrderIdOrderByAttemptNumberDesc(orderId).orElse(null);
                if (latest != null && (latest.getStatus() == PaymentTransactionStatus.CREATED
                                || latest.getStatus() == PaymentTransactionStatus.PENDING)) {
                        latest.setStatus(PaymentTransactionStatus.CANCELED);
                        transactionRepository.save(latest);
                }
                orderRepository.save(order);
                return toResponse(order, latest);
        }

        public BillingOrderResponse confirmMockPayment(String tenantId, String orderId) {
                if (!mockConfirmEnabled || configuredProvider != PaymentProviderType.MOCK) {
                        throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                                        "Mock payment confirmation is disabled");
                }
                BillingOrder order = settlementService.settleMockPayment(tenantId, orderId);
                if (order.getStatus() == BillingOrderStatus.PAID && order.getFulfilledAt() != null) {
                        return getOrder(tenantId, orderId);
                }
                try {
                        subscriptionService.fulfillPaidOrderChange(
                                        tenantId,
                                        order.getRequestedByUserId(),
                                        new SubscriptionChangePreviewRequest(
                                                        order.getPlanCodeSnapshot(), order.getBillingCycle(),
                                                        order.isRenewEarly(), order.isApplyImmediately()));
                        settlementService.recordFulfillment(orderId, null, null, null);
                } catch (RuntimeException exception) {
                        settlementService.recordFulfillment(
                                        orderId,
                                        "SUBSCRIPTION_FULFILLMENT_FAILED",
                                        "Payment was received, but the plan could not be applied automatically.",
                                        exception.getClass().getName() + ": " + exception.getMessage());
                        log.error("Payment succeeded but subscription fulfillment failed orderId={} tenantId={}",
                                        orderId, tenantId, exception);
                }
                return getOrder(tenantId, orderId);
        }

        private BillingOrder requireTenantOrder(String tenantId, String orderId) {
                return orderRepository.findByIdAndTenantId(orderId, tenantId)
                                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                                                "ORDER_NOT_FOUND"));
        }

        private BillingOrderResponse toResponse(BillingOrder order) {
                PaymentTransaction latest = transactionRepository
                                .findFirstByBillingOrderIdOrderByAttemptNumberDesc(order.getId()).orElse(null);
                return toResponse(order, latest);
        }

        private BillingOrderResponse toResponse(BillingOrder order, PaymentTransaction latest) {
                PaymentAttemptResponse payment = latest == null ? null
                                : new PaymentAttemptResponse(
                                                latest.getId(), latest.getAttemptNumber(), latest.getProvider(),
                                                latest.getStatus(),
                                                latest.getCheckoutUrl(), latest.getQrUrl(), latest.getPaymentContent(),
                                                latest.getBankPublicId(),
                                                latest.getFailureCode() == null || latest.getFailureCode().isBlank()
                                                                ? null
                                                                : "PAYMENT_FAILED",
                                                latest.getFailureMessage() == null
                                                                || latest.getFailureMessage().isBlank() ? null
                                                                                : "The payment attempt failed. Please try again or contact support.",
                                                latest.getCreatedAt(), latest.getSucceededAt());
                long totalMinor = order.getTotalMinor() != null ? order.getTotalMinor() : 0L;
                long subtotalMinor = order.getSubtotalMinor() != null ? order.getSubtotalMinor() : totalMinor;
                long discountMinor = order.getDiscountMinor() != null ? order.getDiscountMinor() : 0L;
                long taxMinor = order.getTaxMinor() != null ? order.getTaxMinor() : 0L;
                return new BillingOrderResponse(
                                order.getId(), order.getOrderNumber(), order.getType(), order.getStatus(),
                                order.getPlanCodeSnapshot(), order.getPlanNameSnapshot(), order.getBillingCycle(),
                                subtotalMinor, discountMinor, taxMinor,
                                totalMinor, order.getCurrency(), order.getRequestedByUserId(),
                                order.getRequestedByAgentId(), order.getExpiresAt(), order.getPaidAt(),
                                order.getCanceledAt(), order.getFulfilledAt(), order.getPublicErrorCode(),
                                order.getFulfillmentError() == null || order.getFulfillmentError().isBlank() ? null
                                                : "Your payment requires further review. Please contact support.",
                                order.getCreatedAt(), payment);
        }

        private void requireNoUnfulfilledPaidReviewOrder(String tenantId) {
                if (orderRepository.existsUnfulfilledPaidReviewOrder(tenantId)) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT,
                                        "PAYMENT_REVIEW_REQUIRED: A confirmed payment is pending manual reconciliation for this workspace. Please contact support before creating a new order.");
                }
        }

        private void validateCreateRequest(CreateBillingOrderRequest request) {
                if (request == null || request.targetPlanCode() == null || request.targetPlanCode().isBlank()) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "targetPlanCode is required");
                }
                if (request.billingCycle() == null) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "billingCycle is required");
                }
                if (request.idempotencyKey() == null || request.idempotencyKey().isBlank()
                                || request.idempotencyKey().length() > 100) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid idempotencyKey is required");
                }
        }

        BillingOrderResponse reconcileOpenOrder(String tenantId, CreateBillingOrderRequest request) {
                requireNoUnfulfilledPaidReviewOrder(tenantId);
                BillingOrder open = orderRepository.findFirstByTenantIdAndStatusInOrderByCreatedAtDesc(
                                tenantId, Set.of(BillingOrderStatus.PENDING_PAYMENT, BillingOrderStatus.PROCESSING))
                                .orElse(null);
                if (open == null)
                        return null;
                if (open.getStatus() == BillingOrderStatus.PROCESSING) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT,
                                        "PAYMENT_PROCESSING: A successful payment is still applying to this workspace");
                }

                LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
                PaymentTransaction latest = transactionRepository
                                .findFirstByBillingOrderIdOrderByAttemptNumberDesc(open.getId()).orElse(null);
                if (!open.getExpiresAt().isAfter(now)) {
                        expireOpenOrder(open, latest);
                        return null;
                }

                boolean sameCheckout = open.getPlanCodeSnapshot().equalsIgnoreCase(request.targetPlanCode().trim())
                                && open.getBillingCycle() == request.billingCycle()
                                && open.isRenewEarly() == request.renewEarly()
                                && open.isApplyImmediately() == request.applyImmediately();
                if (sameCheckout) {
                        if (request.expectedTotalMinor() != null
                                        && !request.expectedTotalMinor().equals(open.getTotalMinor())) {
                                throw new ResponseStatusException(HttpStatus.CONFLICT,
                                                "OPEN_ORDER_PRICE_MISMATCH: An unpaid order (" + open.getOrderNumber()
                                                                + ") is already open at the previous price. Resume that order from payment history or cancel it first to checkout at the new price.");
                        }
                        return toResponse(open, latest);
                }

                cancelOpenOrder(open, latest, now);
                return null;
        }

        private void expireOpenOrder(BillingOrder order, PaymentTransaction payment) {
                order.setStatus(BillingOrderStatus.EXPIRED);
                if (payment != null && (payment.getStatus() == PaymentTransactionStatus.CREATED
                                || payment.getStatus() == PaymentTransactionStatus.PENDING)) {
                        payment.setStatus(PaymentTransactionStatus.EXPIRED);
                        transactionRepository.save(payment);
                }
                // The partial unique index only permits one PENDING_PAYMENT/PROCESSING
                // order per tenant. Flush this status transition before Hibernate tries
                // to INSERT the replacement order in the same transaction.
                orderRepository.saveAndFlush(order);
        }

        void cancelOpenOrder(BillingOrder order, PaymentTransaction payment, LocalDateTime now) {
                order.setStatus(BillingOrderStatus.CANCELED);
                order.setCanceledAt(now);
                if (payment != null && (payment.getStatus() == PaymentTransactionStatus.CREATED
                                || payment.getStatus() == PaymentTransactionStatus.PENDING)) {
                        payment.setStatus(PaymentTransactionStatus.CANCELED);
                        transactionRepository.save(payment);
                }
                // Do not leave this UPDATE queued in the persistence context. Hibernate
                // may otherwise execute the new order INSERT first and collide with
                // uk_billing_order_one_open_per_tenant.
                orderRepository.saveAndFlush(order);
        }

        private BillingOrderType mapOrderType(String action) {
                return switch (action) {
                        case "CONVERT_TRIAL_TO_PAID" -> BillingOrderType.TRIAL_CONVERSION;
                        case "REACTIVATE_SUBSCRIPTION" -> BillingOrderType.REACTIVATION;
                        case "UPGRADE" -> BillingOrderType.UPGRADE;
                        case "DOWNGRADE" -> BillingOrderType.DOWNGRADE;
                        case "CHANGE_BILLING_CYCLE" -> BillingOrderType.CHANGE_BILLING_CYCLE;
                        case "RENEW_EARLY" -> BillingOrderType.RENEWAL;
                        case "RETRY_PAYMENT" -> BillingOrderType.PAYMENT_RECOVERY;
                        case "RESUME_SUBSCRIPTION" -> BillingOrderType.SUBSCRIPTION_RESUMED;
                        default -> BillingOrderType.NEW_SUBSCRIPTION;
                };
        }

        private String resolveAgentId(String tenantId, String userId) {
                try {
                        return membershipClient.getAgentId(userId, tenantId);
                } catch (RuntimeException exception) {
                        log.warn("Could not resolve billing actor agentId tenantId={} userId={}: {}",
                                        tenantId, userId, exception.getMessage());
                        return null;
                }
        }

        private String newOrderNumber(LocalDateTime now) {
                return "ORD-" + ORDER_DATE.format(now) + "-"
                                + UUID.randomUUID().toString().replace("-", "").substring(0, 10)
                                                .toUpperCase(Locale.ROOT);
        }
}
