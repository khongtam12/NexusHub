package iuh.fit.workspaceservice.service.billing.payment.apipay;

import iuh.fit.workspaceservice.model.billing.PaymentProviderType;
import iuh.fit.workspaceservice.service.billing.payment.CheckoutCommand;
import iuh.fit.workspaceservice.service.billing.payment.CheckoutResult;
import iuh.fit.workspaceservice.service.billing.payment.PaymentProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

import static org.springframework.http.HttpStatus.BAD_GATEWAY;
import static org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE;

@Component
public class ApiPayPaymentProvider implements PaymentProvider {
    private final RestClient client;
    private final String accessKey;
    private final String secretKey;
    private final String bankPublicId;
    private final boolean sandbox;

    public ApiPayPaymentProvider(
            @Value("${billing.payment.apipay.base-url:https://app.apipay.vn}") String baseUrl,
            @Value("${billing.payment.apipay.access-key:}") String accessKey,
            @Value("${billing.payment.apipay.secret-key:}") String secretKey,
            @Value("${billing.payment.apipay.bank-public-id:}") String bankPublicId,
            @Value("${billing.payment.apipay.sandbox:true}") boolean sandbox,
            @Value("${billing.payment.apipay.connect-timeout:PT5S}") Duration connectTimeout,
            @Value("${billing.payment.apipay.read-timeout:PT15S}") Duration readTimeout) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(connectTimeout);
        requestFactory.setReadTimeout(readTimeout);
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
        this.accessKey = accessKey;
        this.secretKey = secretKey;
        this.bankPublicId = bankPublicId;
        this.sandbox = sandbox;
    }

    @Override
    public PaymentProviderType type() {
        return PaymentProviderType.APIPAY;
    }

    @Override
    public CheckoutResult createCheckout(CheckoutCommand command) {
        requireConfiguration();
        if (!"VND".equalsIgnoreCase(command.currency())) {
            throw new ResponseStatusException(BAD_GATEWAY,
                    "APIPAY_UNSUPPORTED_CURRENCY: APIpay checkout requires VND");
        }
        String auth = Base64.getEncoder().encodeToString(
                (accessKey + ":" + secretKey).getBytes(StandardCharsets.UTF_8));
        try {
            ApiPayCreatePaymentResponse response = client.post()
                    .uri("/v1/client/payment-requests")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + auth)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new ApiPayCreatePaymentRequest(
                            bankPublicId, Long.toString(command.amountMinor()), command.orderNumber()))
                    .retrieve()
                    .body(ApiPayCreatePaymentResponse.class);
            ApiPayCreatePaymentResponse.Data data = response == null ? null : response.data();
            if (data == null || blank(data.publicId()) || blank(data.payUrl())) {
                throw new ResponseStatusException(BAD_GATEWAY,
                        "APIPAY_INVALID_RESPONSE: publicId or payUrl is missing");
            }
            if (!Long.toString(command.amountMinor()).equals(data.amount())
                    || !command.orderNumber().equals(data.content())) {
                throw new ResponseStatusException(BAD_GATEWAY,
                        "APIPAY_INVALID_RESPONSE: amount or payment content does not match the order");
            }
            return new CheckoutResult(
                    data.publicId(), null, data.payUrl(), data.qrUrl(),
                    data.content(), bankPublicId, sandbox);
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new ResponseStatusException(BAD_GATEWAY,
                    "APIPAY_CHECKOUT_FAILED: APIpay is temporarily unavailable", exception);
        }
    }

    private void requireConfiguration() {
        if (blank(accessKey) || blank(secretKey) || blank(bankPublicId)) {
            throw new ResponseStatusException(SERVICE_UNAVAILABLE,
                    "APIPAY_NOT_CONFIGURED: access key, secret key and bank public id are required");
        }
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
