package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.model.billing.BillingOrderStatus;
import iuh.fit.workspaceservice.repository.billing.BillingOrderRepository;
import iuh.fit.workspaceservice.service.billing.apipay.ApiPayWebhookService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Component
@RequiredArgsConstructor
@Slf4j
public class ApiPayFulfillmentRecoveryScheduler {
    private final BillingOrderRepository orderRepository;
    private final ApiPayWebhookService webhookService;

    @Value("${billing.payment.fulfillment-recovery.stale-seconds:60}")
    private long staleSeconds;

    @Scheduled(fixedDelayString = "${billing.payment.fulfillment-recovery.fixed-delay-ms:60000}")
    public void recoverProcessingOrders() {
        LocalDateTime staleBefore = LocalDateTime.now(ZoneOffset.UTC).minusSeconds(staleSeconds);
        orderRepository.findStaleRecoverableOrders(
                        BillingOrderStatus.PROCESSING, staleBefore, PageRequest.of(0, 100))
                .forEach(order -> {
                    try {
                        webhookService.retryFulfillment(order.getId());
                    } catch (RuntimeException exception) {
                        log.error("Could not recover paid billing order fulfillment orderId={}",
                                order.getId(), exception);
                    }
                });
    }
}
