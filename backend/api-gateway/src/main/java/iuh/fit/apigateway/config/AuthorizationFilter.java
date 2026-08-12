package iuh.fit.apigateway.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.Map;

@Slf4j
@Component
public class AuthorizationFilter implements WebFilter {

    private static final org.slf4j.Logger log =
            org.slf4j.LoggerFactory.getLogger(AuthorizationFilter.class);

    private final ReactiveStringRedisTemplate redisTemplate;
    private final WebClient webClient;
    private final ObjectMapper objectMapper;

    // Map ánh xạ các URL Path Prefix với Module Key tương ứng
    private static final Map<String, String> PATH_MODULE_MAP = Map.of(
            "/api/v1/tenant", "settings",
            "/api/v1/member", "inbox",
            "/api/v1/reports", "reports",
            "/api/v1/knowledge", "knowledge",
            "/api/v1/automation", "automation",
            "/api/v1/outbound", "outbound",
            "/api/v1/operator", "operator",
            "/api/v1/apps", "apps_integrations",
            "/api/v1/data", "data_security"
    );

    public AuthorizationFilter(
            ReactiveStringRedisTemplate redisTemplate,
            WebClient.Builder webClientBuilder,
            @Value("${tenantmember.service.base-url:http://localhost:8083}") String membershipBaseUrl) {
        this.redisTemplate = redisTemplate;
        this.webClient = webClientBuilder.baseUrl(membershipBaseUrl).build();
        this.objectMapper = new ObjectMapper();
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String path = exchange.getRequest().getURI().getPath();
        String userId = exchange.getRequest().getHeaders().getFirst("X-User-Id");
        String tenantId = exchange.getRequest().getHeaders().getFirst("X-Tenant-Id");

        // Các public API hoặc Request thiếu Header -> Cho phép đi tiếp
        if (isPublicPath(path) || userId == null || tenantId == null) {
            return chain.filter(exchange);
        }

        String cacheKey = "perm:" + tenantId + ":" + userId;

        // 1. Kiểm tra trong Redis Cache (< 1ms)
        return redisTemplate.opsForValue().get(cacheKey)
                .onErrorResume(e -> {
                    log.warn("Redis read error for key={}: {}. Falling back to DB.", cacheKey, e.getMessage());
                    return Mono.empty();
                })
                // 2. CACHE MISS: Dùng Mono.defer để chỉ gọi fetchAndCachePermissions khi thực sự rỗng
                .switchIfEmpty(Mono.defer(() -> fetchAndCachePermissions(tenantId, userId, cacheKey)))
                .flatMap(jsonPermissions -> {
                    // 3. Thẩm định quyền ĐỘNG dựa trên JSON
                    if (isForbiddenPath(path, jsonPermissions)) {
                        log.warn("Blocking forbidden request for path={}, tenantId={}, userId={}", path, tenantId, userId);
                        exchange.getResponse().setStatusCode(HttpStatus.FORBIDDEN);
                        return exchange.getResponse().setComplete();
                    }

                    return chain.filter(exchange);
                })
                .onErrorResume(e -> {
                    log.error("Unhandled error in AuthorizationFilter for path={}: {}", path, e.getMessage(), e);
                    // Fail-safe: Nếu filter gặp lỗi bất ngờ, cho phép request trôi tiếp thay vì trả 500
                    return chain.filter(exchange);
                });
    }


    private Mono<String> fetchAndCachePermissions(String tenantId, String userId, String cacheKey) {
        return webClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/api/v1/member/permissions/user")
                        .queryParam("tenantId", tenantId)
                        .queryParam("userId", userId)
                        .build())
                .retrieve()
                .bodyToMono(String.class)
                .flatMap(jsonPerms -> {
                    if (jsonPerms != null && !jsonPerms.isBlank() && !jsonPerms.equals("{}")) {
                        return redisTemplate.opsForValue()
                                .set(cacheKey, jsonPerms, Duration.ofMinutes(30))
                                .onErrorResume(err -> {
                                    log.warn("Failed to set Redis cache for key={}: {}", cacheKey, err.getMessage());
                                    return Mono.just(true);
                                })
                                .thenReturn(jsonPerms);
                    }
                    return Mono.just(jsonPerms != null ? jsonPerms : "");
                })
                .onErrorResume(e -> {
                    log.warn("Failed to fetch permissions from membership-service for tenantId={}, userId={}: {}",
                            tenantId, userId, e.getMessage());
                    return Mono.just("");
                });
    }

    private boolean isPublicPath(String path) {
        return path.startsWith("/ws") ||
               path.startsWith("/api/v1/public") ||
               path.startsWith("/api/v1/auth") ||
               path.startsWith("/api/v1/member/invitation/accept") ||
               path.startsWith("/api/v1/permissions");
    }

    /**
     * THẨM ĐỊNH QUYỀN ĐỘNG (GENERIC AUTHORIZATION EVALUATOR)
     */
    private boolean isForbiddenPath(String path, String jsonPermissions) {
        String moduleKey = resolveModuleKey(path);
        if (moduleKey == null) {
            return false;
        }

        if (jsonPermissions == null || jsonPermissions.isBlank() || jsonPermissions.equals("{}")) {
            log.warn("Access DENIED for path={} (module={}) because permissions are unavailable", path, moduleKey);
            return true;
        }

        try {
            JsonNode root = objectMapper.readTree(jsonPermissions);
            JsonNode moduleNode = root.get(moduleKey);

            if (moduleNode == null || moduleNode.isNull()) {
                log.warn("Access DENIED for path={} (module={}) because module permission is missing", path, moduleKey);
                return true;
            }

            String access = moduleNode.path("access").asText("");
            if ("NONE".equalsIgnoreCase(access) || "OFF".equalsIgnoreCase(access)) {
                log.warn("Access DENIED for path={} (module={}) due to access={}", path, moduleKey, access);
                return true; // Bị CẤM!
            }
        } catch (Exception e) {
            log.error("Error parsing permissions JSON for path={}", path, e);
            return true;
        }

        return false;
    }

    private String resolveModuleKey(String path) {
        for (Map.Entry<String, String> entry : PATH_MODULE_MAP.entrySet()) {
            if (path.startsWith(entry.getKey())) {
                return entry.getValue();
            }
        }

        String[] parts = path.split("/");
        if (parts.length >= 4) {
            return parts[3];
        }

        return null;
    }
}
