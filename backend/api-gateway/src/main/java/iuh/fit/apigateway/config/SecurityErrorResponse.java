package iuh.fit.apigateway.config;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

final class SecurityErrorResponse {
    private SecurityErrorResponse() {}

    static Mono<Void> write(ServerWebExchange exchange, HttpStatus status) {
        boolean unauthorized = status == HttpStatus.UNAUTHORIZED;
        String code = unauthorized ? "UNAUTHENTICATED" : "PERMISSION_DENIED";
        String message = unauthorized ? "Please sign in to continue." : "You do not have permission to perform this action.";
        return write(exchange, status, code, message);
    }

    // Code and message are fixed gateway messages, never request-derived.
    static Mono<Void> write(ServerWebExchange exchange, HttpStatus status, String code, String message) {
        String traceId = UUID.randomUUID().toString();
        String json = "{\"code\":\"" + code + "\",\"message\":\"" + message + "\",\"traceId\":\"" + traceId + "\"}";
        exchange.getResponse().setStatusCode(status);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        exchange.getResponse().getHeaders().set("X-Trace-Id", traceId);
        if (status == HttpStatus.UNAUTHORIZED) exchange.getResponse().getHeaders().set(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        DataBuffer body = exchange.getResponse().bufferFactory().wrap(json.getBytes(StandardCharsets.UTF_8));
        return exchange.getResponse().writeWith(Mono.just(body));
    }
}
