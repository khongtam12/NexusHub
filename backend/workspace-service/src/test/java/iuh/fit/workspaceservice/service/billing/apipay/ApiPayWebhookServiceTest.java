package iuh.fit.workspaceservice.service.billing.apipay;

import tools.jackson.databind.ObjectMapper;
import iuh.fit.workspaceservice.model.billing.PaymentProviderType;
import iuh.fit.workspaceservice.model.billing.PaymentWebhookEvent;
import iuh.fit.workspaceservice.model.billing.PaymentWebhookStatus;
import iuh.fit.workspaceservice.repository.billing.BillingOrderRepository;
import iuh.fit.workspaceservice.repository.billing.PaymentTransactionRepository;
import iuh.fit.workspaceservice.repository.billing.PaymentWebhookEventRepository;
import iuh.fit.workspaceservice.service.billing.SubscriptionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ApiPayWebhookServiceTest {
    private static final String SECRET = "webhook-secret";

    @Mock BillingOrderRepository orderRepository;
    @Mock PaymentTransactionRepository transactionRepository;
    @Mock PaymentWebhookEventRepository webhookEventRepository;
    @Mock SubscriptionService subscriptionService;

    private ApiPayWebhookService service;

    @BeforeEach
    void setUp() {
        service = new ApiPayWebhookService(new ObjectMapper(), orderRepository, transactionRepository,
                webhookEventRepository, subscriptionService);
        ReflectionTestUtils.setField(service, "webhookSecret", SECRET);
        ReflectionTestUtils.setField(service, "sandboxMode", true);
    }

    @Test
    void rejectsWebhookBeforeReadingRepositoriesWhenSignatureIsInvalid() {
        byte[] body = payload(false, false).getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> service.handle(body, "00"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("APIPAY_WEBHOOK_INVALID_SIGNATURE");

        verifyNoInteractions(orderRepository, transactionRepository, webhookEventRepository, subscriptionService);
    }

    @Test
    void sandboxWebhookIsProcessedWhenSandboxModeIsEnabled() throws Exception {
        byte[] body = sandboxPayload().getBytes(StandardCharsets.UTF_8);
        when(webhookEventRepository.findByProviderAndProviderEventId(PaymentProviderType.APIPAY, "tx-123"))
                .thenReturn(Optional.empty());
        when(orderRepository.findByOrderNumberForUpdate("ORD-123")).thenReturn(Optional.empty());

        service.handle(body, signature(body));

        ArgumentCaptor<PaymentWebhookEvent> eventCaptor = ArgumentCaptor.forClass(PaymentWebhookEvent.class);
        verify(webhookEventRepository, times(2)).save(eventCaptor.capture());
        PaymentWebhookEvent event = eventCaptor.getValue();
        assertThat(event.isSandbox()).isTrue();
        assertThat(event.getStatus()).isEqualTo(PaymentWebhookStatus.REJECTED);
        assertThat(event.getErrorMessage()).contains("No order matches");
        assertThat(event.getProcessedAt()).isNotNull();
        verify(orderRepository).findByOrderNumberForUpdate("ORD-123");
        verifyNoInteractions(transactionRepository, subscriptionService);
    }

    @Test
    void liveTestWebhookIsRecordedButNeverSettlesAnOrder() throws Exception {
        byte[] body = payload(false, true).getBytes(StandardCharsets.UTF_8);
        when(webhookEventRepository.findByProviderAndProviderEventId(PaymentProviderType.APIPAY, "tx-123"))
                .thenReturn(Optional.empty());

        service.handle(body, signature(body));

        ArgumentCaptor<PaymentWebhookEvent> eventCaptor = ArgumentCaptor.forClass(PaymentWebhookEvent.class);
        verify(webhookEventRepository, times(2)).save(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getStatus()).isEqualTo(PaymentWebhookStatus.IGNORED_TEST);
        verifyNoInteractions(orderRepository, transactionRepository, subscriptionService);
    }

    @Test
    void sandboxWebhookIsRejectedWhenServiceRunsInLiveMode() throws Exception {
        ReflectionTestUtils.setField(service, "sandboxMode", false);
        byte[] body = payload(true, false).getBytes(StandardCharsets.UTF_8);
        when(webhookEventRepository.findByProviderAndProviderEventId(PaymentProviderType.APIPAY, "tx-123"))
                .thenReturn(Optional.empty());

        service.handle(body, signature(body));

        ArgumentCaptor<PaymentWebhookEvent> eventCaptor = ArgumentCaptor.forClass(PaymentWebhookEvent.class);
        verify(webhookEventRepository, times(2)).save(eventCaptor.capture());
        PaymentWebhookEvent event = eventCaptor.getValue();
        assertThat(event.getStatus()).isEqualTo(PaymentWebhookStatus.REJECTED);
        assertThat(event.getErrorMessage()).contains("configured APIpay environment");
        verifyNoInteractions(orderRepository, transactionRepository, subscriptionService);
    }

    @Test
    void duplicateProviderEventIsAcknowledgedWithoutApplyingPaymentAgain() throws Exception {
        byte[] body = payload(false, false).getBytes(StandardCharsets.UTF_8);
        when(webhookEventRepository.findByProviderAndProviderEventId(PaymentProviderType.APIPAY, "tx-123"))
                .thenReturn(Optional.of(PaymentWebhookEvent.builder().providerEventId("tx-123").build()));

        service.handle(body, signature(body));

        verify(webhookEventRepository, never()).save(any());
        verifyNoInteractions(orderRepository, transactionRepository, subscriptionService);
    }

    @Test
    void extractsOrderNumberFromRealBankTransferContentWithoutHyphens() {
        assertThat(ApiPayWebhookService.extractOrderNumber(
                "TKP#TGE61115220522VCB#6325MSCBDL1UZ4Q7.ORD2026112160C64C7F72.20261121.180258.0347624338.KHONG VAN TAM.970422"))
                .isEqualTo("ORD-20261121-60C64C7F72");
        assertThat(ApiPayWebhookService.extractOrderNumber(
                "TKP#TGE61115220522VCB#020097042211211805362026LI23312001.11617.180537.ORD2026112160C64C7F72"))
                .isEqualTo("ORD-20261121-60C64C7F72");
        assertThat(ApiPayWebhookService.extractOrderNumber("ORD-20261121-60C64C7F72"))
                .isEqualTo("ORD-20261121-60C64C7F72");
    }

    private String payload(boolean sandbox, boolean liveTest) {
        return """
                {"event":"transaction.in","sandbox":%s,"liveTest":%s,"data":{
                "transactionId":"tx-123","amount":"12380000","content":"ORD-123",
                "bankAccountPublicId":"bank-1","type":"IN"}}
                """.formatted(sandbox, liveTest);
    }

    private String sandboxPayload() {
        return """
                {"event":"transaction.in","sandbox":true,"data":{
                "publicId":"tx-123","amount":"12380000","content":"ORD-123",
                "status":"SUCCESS","type":"IN"}}
                """;
    }

    private String signature(byte[] body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(body));
    }
}
