package iuh.fit.apigateway.exception;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.reactive.error.ErrorWebExceptionHandler;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

@Order(-2)
@Component
public class GlobalErrorWebExceptionHandler implements ErrorWebExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalErrorWebExceptionHandler.class);
    private final ObjectMapper objectMapper;

    public GlobalErrorWebExceptionHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable error) {
        if (exchange.getResponse().isCommitted()) {
            return Mono.error(error);
        }

        String traceId = UUID.randomUUID().toString();
        HttpStatus status = error instanceof ResponseStatusException responseStatus
                ? HttpStatus.valueOf(responseStatus.getStatusCode().value())
                : HttpStatus.INTERNAL_SERVER_ERROR;
        String code = status.is5xxServerError() ? "INTERNAL_ERROR" : "REQUEST_REJECTED";
        String message = status.is5xxServerError()
                ? "An unexpected error occurred. Please try again."
                : "The request could not be processed.";

        if (status.is5xxServerError()) {
            log.error("Unhandled gateway exception traceId={} path={}", traceId,
                    exchange.getRequest().getPath(), error);
        } else {
            log.warn("Gateway request rejected traceId={} path={} status={}", traceId,
                    exchange.getRequest().getPath(), status.value());
        }

        exchange.getResponse().setStatusCode(status);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        exchange.getResponse().getHeaders().set("X-Trace-Id", traceId);
        byte[] bytes = encode(Map.of("code", code, "message", message, "traceId", traceId));
        DataBuffer buffer = exchange.getResponse().bufferFactory().wrap(bytes);
        return exchange.getResponse().writeWith(Mono.just(buffer));
    }

    private byte[] encode(Map<String, String> body) {
        try {
            return objectMapper.writeValueAsBytes(body);
        } catch (JsonProcessingException ignored) {
            String traceId = body.getOrDefault("traceId", UUID.randomUUID().toString());
            return ("{\"code\":\"INTERNAL_ERROR\",\"message\":\"An unexpected error occurred.\","
                    + "\"traceId\":\"" + traceId + "\"}")
                    .getBytes(StandardCharsets.UTF_8);
        }
    }
}
