package iuh.fit.workspaceservice.service.billing.payment.apipay;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import iuh.fit.workspaceservice.service.billing.payment.CheckoutCommand;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class ApiPayPaymentProviderTest {
    private HttpServer server;
    private String baseUrl;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stopServer() {
        if (server != null) server.stop(0);
    }

    @Test
    void createsPaymentRequestWithServerCalculatedAmountAndOrderNumber() {
        AtomicReference<String> authorization = new AtomicReference<>();
        AtomicReference<String> requestBody = new AtomicReference<>();
        server.createContext("/v1/client/payment-requests", exchange -> {
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            respond(exchange, 200, """
                    {"statusCode":200,"data":{"publicId":"pay-123","payUrl":"https://pay.example/123",
                    "qrUrl":"https://pay.example/123.png","amount":"12380000","content":"ORD-123"}}
                    """);
        });
        ApiPayPaymentProvider provider = provider(false);

        var result = provider.createCheckout(
                new CheckoutCommand("order-id", "ORD-123", 12_380_000L, "VND", 1));

        assertThat(authorization.get()).isEqualTo("Bearer " + Base64.getEncoder()
                .encodeToString("access:secret".getBytes(StandardCharsets.UTF_8)));
        assertThat(requestBody.get()).contains("\"bankPublicId\":\"bank-1\"")
                .contains("\"amount\":\"12380000\"")
                .contains("\"content\":\"ORD-123\"");
        assertThat(result.providerCheckoutId()).isEqualTo("pay-123");
        assertThat(result.checkoutUrl()).isEqualTo("https://pay.example/123");
        assertThat(result.qrUrl()).isEqualTo("https://pay.example/123.png");
        assertThat(result.paymentContent()).isEqualTo("ORD-123");
        assertThat(result.bankPublicId()).isEqualTo("bank-1");
        assertThat(result.sandbox()).isFalse();
    }

    private ApiPayPaymentProvider provider(boolean sandbox) {
        return new ApiPayPaymentProvider(baseUrl, "access", "secret", "bank-1", sandbox,
                Duration.ofSeconds(2), Duration.ofSeconds(2));
    }

    private void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
