package iuh.fit.workspaceservice.service.billing.apipay;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import iuh.fit.workspaceservice.dto.request.SubscriptionChangePreviewRequest;
import iuh.fit.workspaceservice.model.billing.*;
import iuh.fit.workspaceservice.repository.billing.BillingOrderRepository;
import iuh.fit.workspaceservice.repository.billing.PaymentTransactionRepository;
import iuh.fit.workspaceservice.repository.billing.PaymentWebhookEventRepository;
import iuh.fit.workspaceservice.service.billing.SubscriptionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@Slf4j
public class ApiPayWebhookService {
    private static final Pattern ORDER_NUMBER_PATTERN = Pattern
            .compile("(?i)(?<![A-Z0-9])ORD-?(\\d{8})-?([A-Z0-9]{8,12})(?![A-Z0-9])");

    private final ObjectMapper objectMapper;
    private final BillingOrderRepository orderRepository;
    private final PaymentTransactionRepository transactionRepository;
    private final PaymentWebhookEventRepository webhookEventRepository;
    private final SubscriptionService subscriptionService;
    private final ObjectProvider<TopupWebhookHandler> topupWebhookHandlerProvider;

    @Autowired
    public ApiPayWebhookService(
            ObjectMapper objectMapper,
            BillingOrderRepository orderRepository,
            PaymentTransactionRepository transactionRepository,
            PaymentWebhookEventRepository webhookEventRepository,
            SubscriptionService subscriptionService,
            ObjectProvider<TopupWebhookHandler> topupWebhookHandlerProvider) {
        this.objectMapper = objectMapper;
        this.orderRepository = orderRepository;
        this.transactionRepository = transactionRepository;
        this.webhookEventRepository = webhookEventRepository;
        this.subscriptionService = subscriptionService;
        this.topupWebhookHandlerProvider = topupWebhookHandlerProvider;
    }

    public ApiPayWebhookService(
            ObjectMapper objectMapper,
            BillingOrderRepository orderRepository,
            PaymentTransactionRepository transactionRepository,
            PaymentWebhookEventRepository webhookEventRepository,
            SubscriptionService subscriptionService) {
        this(objectMapper, orderRepository, transactionRepository, webhookEventRepository, subscriptionService, null);
    }

    @Value("${billing.payment.apipay.webhook-secret:}")
    private String webhookSecret;

    @Value("${billing.payment.apipay.sandbox:true}")
    private boolean sandboxMode;

    @Transactional
    public void handle(byte[] rawBody, String signature) {
        verifySignature(rawBody, signature);
        JsonNode root = parse(rawBody);
        JsonNode data = root.path("data");
        String eventType = text(root, "event");
        // Live deliveries may call this transactionId while APIpay Sandbox
        // currently sends the same provider identifier as publicId.
        String transactionId = firstNonBlank(text(data, "transactionId"), text(data, "publicId"));
        String payloadHash = sha256(rawBody);
        String eventId = transactionId == null ? "payload:" + payloadHash : transactionId;

        if (webhookEventRepository.findByProviderAndProviderEventId(PaymentProviderType.APIPAY, eventId)
                .isPresent())
            return;

        PaymentWebhookEvent event = PaymentWebhookEvent.builder()
                .provider(PaymentProviderType.APIPAY)
                .providerEventId(eventId)
                .eventType(eventType == null ? "UNKNOWN" : eventType)
                .sandbox(root.path("sandbox").asBoolean(false))
                .liveTest(root.path("liveTest").asBoolean(false))
                .rawPayload(new String(rawBody, StandardCharsets.UTF_8))
                .payloadHash(payloadHash)
                .status(PaymentWebhookStatus.RECEIVED)
                .build();
        try {
            webhookEventRepository.save(event);
            webhookEventRepository.flush();
        } catch (DataIntegrityViolationException duplicateEvent) {
            log.info("Ignoring duplicate APIpay webhook eventId={}", eventId);
            return;
        }

        // APIpay Live Test is only a delivery/connectivity probe. It must never
        // settle a real order, even when it is sent to the live webhook URL.
        if (event.isLiveTest()) {
            finish(event, PaymentWebhookStatus.IGNORED_TEST, null);
            return;
        }
        // A sandbox checkout is allowed to complete only while this service is
        // explicitly running in sandbox mode. This prevents test transactions
        // from changing subscriptions after production credentials are enabled,
        // and prevents live transactions from entering a sandbox deployment.
        if (event.isSandbox() != sandboxMode) {
            finish(event, PaymentWebhookStatus.REJECTED,
                    "Webhook environment does not match the configured APIpay environment");
            return;
        }
        if (!"transaction.in".equals(eventType)) {
            finish(event, PaymentWebhookStatus.REJECTED, "Unsupported event type");
            return;
        }
        if (transactionId == null || text(data, "content") == null || text(data, "amount") == null) {
            finish(event, PaymentWebhookStatus.REJECTED, "Required transaction fields are missing");
            return;
        }

        String rawContent = text(data, "content");
        String topupOrderNumber = TopupWebhookHandler.extractTopupOrderNumber(rawContent);
        if (topupOrderNumber != null && topupWebhookHandlerProvider != null) {
            TopupWebhookHandler topupHandler = topupWebhookHandlerProvider.getIfAvailable();
            if (topupHandler != null) {
                String transactionType = text(data, "type");
                if (transactionType != null && !"IN".equalsIgnoreCase(transactionType)) {
                    finish(event, PaymentWebhookStatus.REJECTED, "Transaction is not incoming");
                    return;
                }
                String transactionStatus = text(data, "status");
                if (transactionStatus != null && !"SUCCESS".equalsIgnoreCase(transactionStatus)) {
                    finish(event, PaymentWebhookStatus.REJECTED, "Transaction is not successful");
                    return;
                }
                long topupAmount = parseAmount(text(data, "amount"));
                TopupWebhookHandler.HandleResult result = topupHandler.handleTopupPayment(
                        topupOrderNumber,
                        eventId,
                        transactionId,
                        topupAmount,
                        text(data, "bankAccountPublicId"),
                        event.isSandbox(),
                        event.getRawPayload());
                finish(event, result.webhookStatus(), result.message());
                return;
            }
        }

        String orderNumber = extractOrderNumber(rawContent);
        BillingOrder order = orderNumber == null
                ? null
                : orderRepository.findByOrderNumberForUpdate(orderNumber).orElse(null);
        if (order == null && rawContent != null && !rawContent.equals(orderNumber)) {
            order = orderRepository.findByOrderNumberForUpdate(rawContent).orElse(null);
        }
        if (order == null) {
            finish(event, PaymentWebhookStatus.REJECTED, "No order matches the payment content");
            return;
        }
        PaymentTransaction payment = transactionRepository
                .findFirstByBillingOrderIdOrderByAttemptNumberDesc(order.getId()).orElse(null);
        event.setPaymentTransaction(payment);
        if (payment == null || payment.getProvider() != PaymentProviderType.APIPAY) {
            finish(event, PaymentWebhookStatus.REJECTED, "No APIpay transaction is attached to the order");
            return;
        }
        if (payment.isProviderSandbox() != event.isSandbox()) {
            finish(event, PaymentWebhookStatus.REJECTED, "Webhook environment does not match checkout environment");
            return;
        }
        String transactionType = text(data, "type");
        if (transactionType != null && !"IN".equalsIgnoreCase(transactionType)) {
            finish(event, PaymentWebhookStatus.REJECTED, "Transaction is not incoming");
            return;
        }
        String transactionStatus = text(data, "status");
        if (transactionStatus != null && !"SUCCESS".equalsIgnoreCase(transactionStatus)) {
            finish(event, PaymentWebhookStatus.REJECTED, "Transaction is not successful");
            return;
        }
        String receivedBankPublicId = text(data, "bankAccountPublicId");
        // Live settlement must always identify the configured receiving bank.
        // Sandbox simulator payloads omit this field, so absence is accepted
        // only in sandbox; a supplied value must still match in both modes.
        if (payment.getBankPublicId() == null
                || (!event.isSandbox() && receivedBankPublicId == null)
                || (receivedBankPublicId != null
                        && !payment.getBankPublicId().equals(receivedBankPublicId))) {
            finish(event, PaymentWebhookStatus.REJECTED, "Receiving bank account does not match");
            return;
        }
        long amount = parseAmount(text(data, "amount"));
        if (amount != payment.getAmountMinor()) {
            finish(event, PaymentWebhookStatus.REJECTED, "Paid amount does not match the order total");
            return;
        }

        PaymentTransaction existingTransaction = transactionRepository
                .findByProviderAndProviderTransactionId(PaymentProviderType.APIPAY, transactionId).orElse(null);
        if (existingTransaction != null && !existingTransaction.getId().equals(payment.getId())) {
            finish(event, PaymentWebhookStatus.REJECTED, "Provider transaction was already used by another order");
            return;
        }
        if (order.getStatus() == BillingOrderStatus.PAID) {
            finish(event, PaymentWebhookStatus.PROCESSED, null);
            return;
        }

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        payment.setProviderTransactionId(transactionId);
        payment.setStatus(PaymentTransactionStatus.SUCCEEDED);
        payment.setSucceededAt(now);
        transactionRepository.save(payment);
        order.setPaidAt(now);

        if (order.getStatus() == BillingOrderStatus.CANCELED
                || order.getStatus() == BillingOrderStatus.EXPIRED) {
            order.setStatus(BillingOrderStatus.NEEDS_REVIEW);
            order.setFulfillmentError("Payment arrived after the order was closed");
            order.setPublicErrorCode("LATE_PAYMENT_REVIEW_REQUIRED");
            order.setInternalDiagnostic("A confirmed payment arrived for a canceled or expired order");
            orderRepository.save(order);
            finish(event, PaymentWebhookStatus.PROCESSED, "Late payment requires manual review");
            return;
        }

        order.setStatus(BillingOrderStatus.PROCESSING);
        order.setFulfillmentError(null);
        order.setPublicErrorCode(null);
        order.setInternalDiagnostic(null);
        orderRepository.save(order);
        fulfill(order);
        finish(event, PaymentWebhookStatus.PROCESSED, null);
    }

    public void fulfill(BillingOrder order) {
        try {
            SubscriptionService.FulfillmentOutcome outcome = subscriptionService.tryFulfillPaidOrderChange(
                    order.getTenant().getId(), order.getRequestedByUserId(),
                    new SubscriptionChangePreviewRequest(
                            order.getPlanCodeSnapshot(), order.getBillingCycle(),
                            order.isRenewEarly(), order.isApplyImmediately()));
            if (outcome == SubscriptionService.FulfillmentOutcome.DEFERRED_SUSPENDED) {
                order.setStatus(BillingOrderStatus.PROCESSING);
                order.setFulfilledAt(null);
                order.setPublicErrorCode("SUBSCRIPTION_SUSPENDED");
                order.setFulfillmentError(
                        "Payment was received while workspace subscription is suspended. Plan will be applied once suspension is lifted.");
                order.setInternalDiagnostic(null);
                log.info(
                        "APIpay payment recorded while subscription suspended; deferring fulfillment orderId={} tenantId={}",
                        order.getId(), order.getTenant().getId());
            } else {
                order.setStatus(BillingOrderStatus.PAID);
                order.setFulfilledAt(LocalDateTime.now(ZoneOffset.UTC));
                order.setFulfillmentError(null);
                order.setPublicErrorCode(null);
                order.setInternalDiagnostic(null);
            }
        } catch (RuntimeException exception) {
            order.setStatus(BillingOrderStatus.PROCESSING);
            order.setPublicErrorCode("SUBSCRIPTION_FULFILLMENT_FAILED");
            order.setFulfillmentError("Payment was received, but the plan could not be applied automatically.");
            order.setInternalDiagnostic(limit(exception.getClass().getName() + ": " + exception.getMessage()));
            log.error("APIpay payment succeeded but subscription fulfillment failed orderId={} tenantId={}",
                    order.getId(), order.getTenant().getId(), exception);
        }
        orderRepository.save(order);
    }

    @Transactional
    public void retryFulfillment(String orderId) {
        BillingOrder order = orderRepository.findByIdForUpdate(orderId).orElse(null);
        if (order == null || order.getStatus() != BillingOrderStatus.PROCESSING)
            return;
        PaymentTransaction payment = transactionRepository
                .findFirstByBillingOrderIdOrderByAttemptNumberDesc(orderId).orElse(null);
        if (payment == null || payment.getStatus() != PaymentTransactionStatus.SUCCEEDED) {
            order.setStatus(BillingOrderStatus.NEEDS_REVIEW);
            order.setFulfillmentError("Order was processing without a confirmed payment transaction");
            order.setPublicErrorCode("PAYMENT_CONFIRMATION_MISSING");
            order.setInternalDiagnostic("Fulfillment recovery found no succeeded payment transaction");
            orderRepository.save(order);
            log.error("Billing order moved to manual review because payment is not confirmed orderId={}", orderId);
            return;
        }
        fulfill(order);
    }

    private void verifySignature(byte[] rawBody, String signature) {
        if (webhookSecret == null || webhookSecret.isBlank() || signature == null || signature.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "APIPAY_WEBHOOK_UNAUTHORIZED");
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(webhookSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expected = mac.doFinal(rawBody);
            byte[] received = HexFormat.of().parseHex(signature.trim());
            if (!MessageDigest.isEqual(expected, received)) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "APIPAY_WEBHOOK_INVALID_SIGNATURE");
            }
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "APIPAY_WEBHOOK_INVALID_SIGNATURE");
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "APIPAY_WEBHOOK_SIGNATURE_ERROR", exception);
        }
    }

    private JsonNode parse(byte[] rawBody) {
        try {
            return objectMapper.readTree(rawBody);
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "APIPAY_WEBHOOK_INVALID_JSON");
        }
    }

    private long parseAmount(String value) {
        try {
            if (value == null || !value.matches("\\d+"))
                throw new NumberFormatException();
            return Long.parseLong(value);
        } catch (NumberFormatException exception) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "APIPAY_WEBHOOK_INVALID_AMOUNT");
        }
    }

    private void finish(PaymentWebhookEvent event, PaymentWebhookStatus status, String message) {
        event.setStatus(status);
        event.setErrorMessage(limit(message));
        event.setProcessedAt(LocalDateTime.now(ZoneOffset.UTC));
        webhookEventRepository.save(event);
    }

    private String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isTextual() && !value.asText().isBlank() ? value.asText() : null;
    }

    private String firstNonBlank(String first, String second) {
        return first != null && !first.isBlank() ? first : second;
    }

    private String sha256(byte[] body) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body));
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private String limit(String value) {
        if (value == null)
            return null;
        return value.length() <= 1000 ? value : value.substring(0, 1000);
    }

    static String extractOrderNumber(String content) {
        if (content == null || content.isBlank()) {
            return null;
        }
        Matcher matcher = ORDER_NUMBER_PATTERN.matcher(content);
        if (matcher.find()) {
            return ("ORD-" + matcher.group(1) + "-" + matcher.group(2)).toUpperCase(Locale.ROOT);
        }
        return content.trim();
    }
}
