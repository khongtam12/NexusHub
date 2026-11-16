package iuh.fit.apigateway.config;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

import static org.assertj.core.api.Assertions.assertThat;

class SecurityErrorResponseTest {
    @Test
    void unauthenticatedResponseContainsSafeContractAndBearerChallenge() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/auth/me"));
        SecurityErrorResponse.write(exchange, HttpStatus.UNAUTHORIZED).block();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(exchange.getResponse().getHeaders().getFirst(HttpHeaders.WWW_AUTHENTICATE)).isEqualTo("Bearer");
        assertThat(exchange.getResponse().getBodyAsString().block())
                .contains("\"code\":\"UNAUTHENTICATED\"", "\"message\":", "\"traceId\":");
    }

    @Test
    void forbiddenResponseContainsSafeContract() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/admin/users"));
        SecurityErrorResponse.write(exchange, HttpStatus.FORBIDDEN).block();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(exchange.getResponse().getBodyAsString().block())
                .contains("\"code\":\"PERMISSION_DENIED\"", "\"message\":", "\"traceId\":");
    }
}
