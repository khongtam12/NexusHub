package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.dto.request.CreateAiCreditTopupOrderRequest;
import iuh.fit.workspaceservice.dto.response.AiCreditTopupOrderResponse;
import iuh.fit.workspaceservice.model.billing.*;
import iuh.fit.workspaceservice.repository.billing.AiCreditTopupOrderRepository;
import iuh.fit.workspaceservice.repository.billing.AiCreditTopupPaymentTransactionRepository;
import iuh.fit.workspaceservice.repository.billing.TenantAiCreditTopupGrantRepository;
import iuh.fit.workspaceservice.repository.billing.TenantSubscriptionRepository;
import iuh.fit.workspaceservice.service.TenantCacheEvictor;
import iuh.fit.workspaceservice.service.billing.payment.CheckoutCommand;
import iuh.fit.workspaceservice.service.billing.payment.CheckoutResult;
import iuh.fit.workspaceservice.service.billing.payment.PaymentProvider;
import iuh.fit.workspaceservice.service.billing.payment.PaymentProviderRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AiCreditTopupServiceTest {

    @Mock
    private AiCreditTopupOrderRepository orderRepository;
    @Mock
    private AiCreditTopupPaymentTransactionRepository transactionRepository;
    @Mock
    private TenantAiCreditTopupGrantRepository grantRepository;
    @Mock
    private TenantSubscriptionRepository subscriptionRepository;
    @Mock
    private SubscriptionService subscriptionService;
    @Mock
    private PaymentProviderRegistry providerRegistry;
    @Mock
    private PaymentProvider paymentProvider;
    @Mock
    private TenantCacheEvictor cacheEvictor;
    @Mock
    private ObjectProvider<RabbitTemplate> rabbitTemplateProvider;

    private AiCreditTopupService service;

    @BeforeEach
    void setUp() {
        service = new AiCreditTopupService(
                orderRepository,
                transactionRepository,
                grantRepository,
                subscriptionRepository,
                subscriptionService,
                providerRegistry,
                cacheEvictor,
                rabbitTemplateProvider);
    }

    @Test
    void createOrder_validAmount_createsTopOrderAndComputesVnd() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        TenantSubscription sub = TenantSubscription.builder()
                .status(SubscriptionStatus.ACTIVE)
                .currentPeriodStart(now.minusDays(5))
                .currentPeriodEnd(now.plusDays(25))
                .build();

        when(orderRepository.findByTenantIdAndIdempotencyKey("t1", "idem-1")).thenReturn(Optional.empty());
        when(subscriptionRepository.findByTenantIdForUpdate("t1")).thenReturn(Optional.of(sub));
        when(providerRegistry.require(PaymentProviderType.MOCK)).thenReturn(paymentProvider);
        when(paymentProvider.createCheckout(any(CheckoutCommand.class))).thenAnswer(inv -> {
            CheckoutCommand cmd = inv.getArgument(0);
            return new CheckoutResult("chk-1", null, "https://pay", "https://qr", cmd.orderNumber(), "bank-1", true);
        });
        when(orderRepository.save(any(AiCreditTopupOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        AiCreditTopupOrderResponse res = service.createOrder(
                "t1", "u1", new CreateAiCreditTopupOrderRequest(5_000L, "idem-1"));

        assertTrue(res.orderNumber().startsWith("TOP-"));
        assertEquals(5_000L, res.creditsAmount());
        assertEquals(250_000L, res.amountVnd());
        assertEquals(50_000L, res.unitPricePer1kVndSnapshot());
        assertEquals(TopupOrderStatus.PENDING, res.status());
        assertEquals(sub.getCurrentPeriodEnd(), res.grantExpiresAtSnapshot());
    }

    @Test
    void createOrder_sameIdempotencyKeyDifferentAmount_throws409() {
        AiCreditTopupOrder existing = AiCreditTopupOrder.builder()
                .id("ord-1")
                .orderNumber("TOP-20261220-AAAAAAAA")
                .tenantId("t1")
                .creditsAmount(5_000L)
                .amountVnd(250_000L)
                .status(TopupOrderStatus.PENDING)
                .build();
        when(orderRepository.findByTenantIdAndIdempotencyKey("t1", "idem-1")).thenReturn(Optional.of(existing));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                service.createOrder("t1", "u1", new CreateAiCreditTopupOrderRequest(10_000L, "idem-1")));
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        assertTrue(ex.getReason().contains("IDEMPOTENCY_CONFLICT"));
    }

    @Test
    void createOrder_invalidStepOrBounds_throws400() {
        ResponseStatusException ex1 = assertThrows(ResponseStatusException.class, () ->
                service.createOrder("t1", "u1", new CreateAiCreditTopupOrderRequest(500L, "idem-1")));
        assertEquals(HttpStatus.BAD_REQUEST, ex1.getStatusCode());

        ResponseStatusException ex2 = assertThrows(ResponseStatusException.class, () ->
                service.createOrder("t1", "u1", new CreateAiCreditTopupOrderRequest(1_500L, "idem-2")));
        assertEquals(HttpStatus.BAD_REQUEST, ex2.getStatusCode());
    }

    @Test
    void mockPayOrder_settlesOrderAndCreatesMicroCreditGrant() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        AiCreditTopupOrder order = AiCreditTopupOrder.builder()
                .id("ord-1")
                .orderNumber("TOP-20261220-BBBBBBBB")
                .tenantId("t1")
                .creditsAmount(5_000L)
                .unitPricePer1kVndSnapshot(50_000L)
                .amountVnd(250_000L)
                .currency("VND")
                .billingPeriodStart(now.minusDays(2))
                .grantExpiresAtSnapshot(now.plusDays(28))
                .paymentExpiresAt(now.plusMinutes(10))
                .status(TopupOrderStatus.PENDING)
                .paymentProvider(PaymentProviderType.MOCK)
                .build();

        when(orderRepository.findByIdAndTenantIdForUpdate("ord-1", "t1")).thenReturn(Optional.of(order));
        when(grantRepository.findByTopupOrderId("ord-1")).thenReturn(Optional.empty());
        when(grantRepository.save(any(TenantAiCreditTopupGrant.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderRepository.save(any(AiCreditTopupOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        AiCreditTopupOrderResponse res = service.mockPayOrder("t1", "ord-1");

        assertEquals(TopupOrderStatus.PAID, res.status());
        assertNotNull(res.paidAt());

        ArgumentCaptor<TenantAiCreditTopupGrant> grantCaptor = ArgumentCaptor.forClass(TenantAiCreditTopupGrant.class);
        verify(grantRepository).save(grantCaptor.capture());
        assertEquals(5_000_000_000L, grantCaptor.getValue().getGrantedMicroCredits());
        assertEquals(order.getGrantExpiresAtSnapshot(), grantCaptor.getValue().getExpiresAt());
        verify(cacheEvictor).evictAfterCommit(contains("t1"));
    }

    @Test
    void createOrder_concurrentSameKey_recheckAfterLockAvoidsDuplicateProviderCall() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        TenantSubscription sub = TenantSubscription.builder()
                .status(SubscriptionStatus.ACTIVE)
                .currentPeriodStart(now.minusDays(5))
                .currentPeriodEnd(now.plusDays(25))
                .build();
        AiCreditTopupOrder existing = AiCreditTopupOrder.builder()
                .id("ord-race")
                .orderNumber("TOP-20261220-CCCCCCCC")
                .tenantId("t1")
                .creditsAmount(5_000L)
                .amountVnd(250_000L)
                .status(TopupOrderStatus.PENDING)
                .build();

        when(orderRepository.findByTenantIdAndIdempotencyKey("t1", "idem-race"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(existing));
        when(subscriptionRepository.findByTenantIdForUpdate("t1")).thenReturn(Optional.of(sub));

        AiCreditTopupOrderResponse res = service.createOrder(
                "t1", "u1", new CreateAiCreditTopupOrderRequest(5_000L, "idem-race"));

        assertEquals("ord-race", res.id());
        verifyNoInteractions(providerRegistry);
        verify(orderRepository, never()).save(any(AiCreditTopupOrder.class));
    }
}

