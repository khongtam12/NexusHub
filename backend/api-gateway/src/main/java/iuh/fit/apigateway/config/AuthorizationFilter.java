package iuh.fit.apigateway.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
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

    // Path chạm resource cụ thể theo id (contact/conversation) — bắt buộc verify user
    // đúng là thành viên của tenant trong X-Tenant-Id, không chỉ "đã đăng nhập" (gap #7b).
    // Whitelist tường minh, không suy theo pattern chung, để không vô tình phủ nhầm path khác.
    private static final java.util.List<String> TENANT_SCOPED_PATH_PREFIXES = java.util.List.of(
            "/api/v1/contacts", "/api/v1/conversations",
            "/api/v1/tags", "/api/v1/attribute-definitions",
            "/api/v1/companies", "/api/v1/segments",
            "/api/v1/channels"
    );

    // Khu vực quản trị không thuộc phạm vi phân quyền theo tenant: identity-service tự
    // xác thực lại scope. Nếu để lọt vào luồng dưới, resolveModuleKey sẽ suy ra module
    // "admin" từ path và chặn nhầm khi request có kèm X-Tenant-Id.
    private static final String ADMIN_PATH_PREFIX = "/api/v1/admin";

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
        if (path.startsWith(ADMIN_PATH_PREFIX)) {
            return chain.filter(exchange);
        }

        String tenantId = exchange.getRequest().getHeaders().getFirst("X-Tenant-Id");
        boolean tenantScoped = isTenantScopedPath(path);

        // KHÔNG đọc userId từ header X-User-Id: header đó do userHeaderFilter set, nhưng
        // filter đó đăng ký addFilterBefore(AUTHENTICATION) nên tại thời điểm nó chạy,
        // exchange.getPrincipal() luôn rỗng (authentication chưa xảy ra) — X-User-Id vì vậy
        // KHÔNG BAO GIỜ được set (đã xác nhận bằng test thật, không phải suy đoán). Tự lấy
        // principal trực tiếp ở đây, không phụ thuộc header không đáng tin cậy đó.
        return resolveAuthContext(exchange)
                .flatMap(authCtx -> processRequest(exchange, chain, path, tenantId, tenantScoped, authCtx));
    }

    private record AuthContext(String userId) {
        static final AuthContext ANONYMOUS = new AuthContext(null);
    }

    private Mono<AuthContext> resolveAuthContext(ServerWebExchange exchange) {
        return exchange.getPrincipal()
                .cast(Authentication.class)
                .map(auth -> new AuthContext(auth.getName()))
                .defaultIfEmpty(AuthContext.ANONYMOUS)
                .onErrorReturn(AuthContext.ANONYMOUS);
    }

    private Mono<Void> processRequest(ServerWebExchange exchange, WebFilterChain chain, String path,
            String tenantId, boolean tenantScoped, AuthContext authCtx) {
        String userId = authCtx.userId();

        // Path tenant-scoped (contacts/conversations) bắt buộc phải có X-Tenant-Id — khác các
        // path còn lại, không được lẳng lặng cho qua chỉ vì thiếu header (gap #7b mục 6).
        if (tenantScoped && userId != null && tenantId == null) {
            log.warn("Rejecting tenant-scoped request without X-Tenant-Id: path={}, userId={}", path, userId);
            exchange.getResponse().setStatusCode(HttpStatus.FORBIDDEN);
            return exchange.getResponse().setComplete();
        }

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
                    if (!tenantScoped) {
                        return evaluateModulePermission(exchange, chain, path, jsonPermissions);
                    }

                    // Path tenant-scoped: phải là THÀNH VIÊN thật của tenant trong X-Tenant-Id
                    // (jsonPermissions == "{}" nghĩa là không phải thành viên — xem
                    // MemberService.getMemberPermissionsJson). Platform admin KHÔNG được miễn
                    // trừ ở đây: gateway không ghi được audit nên việc admin đọc dữ liệu khách
                    // hàng sẽ không để lại vết. Quyền xuyên tenant sẽ mở lại cùng tính năng
                    // impersonate có kiểm soát.
                    boolean isMember = jsonPermissions != null && !jsonPermissions.isBlank()
                            && !jsonPermissions.equals("{}");
                    if (!isMember) {
                        log.warn("Blocking non-member tenant-scoped request: path={}, tenantId={}, userId={}",
                                path, tenantId, userId);
                        exchange.getResponse().setStatusCode(HttpStatus.FORBIDDEN);
                        return exchange.getResponse().setComplete();
                    }
                    return evaluateModulePermission(exchange, chain, path, jsonPermissions);
                })
                .onErrorResume(e -> {
                    log.error("Unhandled error in AuthorizationFilter for path={}: {}", path, e.getMessage(), e);
                    if (tenantScoped) {
                        exchange.getResponse().setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
                        return exchange.getResponse().setComplete();
                    }
                    return chain.filter(exchange);
                });
    }

    private Mono<Void> evaluateModulePermission(ServerWebExchange exchange, WebFilterChain chain,
            String path, String jsonPermissions) {
        // 3. Thẩm định quyền ĐỘNG dựa trên JSON (logic module-permission gốc, không đổi)
        if (isForbiddenPath(path, jsonPermissions)) {
            log.warn("Blocking forbidden request for path={}", path);
            exchange.getResponse().setStatusCode(HttpStatus.FORBIDDEN);
            return exchange.getResponse().setComplete();
        }

        return chain.filter(exchange);
    }

    private boolean isTenantScopedPath(String path) {
        return TENANT_SCOPED_PATH_PREFIXES.stream().anyMatch(path::startsWith);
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
                    return Mono.error(e);
                });
    }

    private boolean isPublicPath(String path) {
        return path.startsWith("/api/v1/auth") ||
               path.startsWith("/api/v1/member/invitation/accept") ||
               path.startsWith("/api/v1/permissions");
    }

    /**
     * THẨM ĐỊNH QUYỀN ĐỘNG (GENERIC AUTHORIZATION EVALUATOR)
     */
    private boolean isForbiddenPath(String path, String jsonPermissions) {
        if (jsonPermissions == null || jsonPermissions.isBlank() || jsonPermissions.equals("{}")) {
            return false;
        }

        String moduleKey = resolveModuleKey(path);
        if (moduleKey == null) {
            return false;
        }

        try {
            JsonNode root = objectMapper.readTree(jsonPermissions);
            JsonNode moduleNode = root.get(moduleKey);

            if (moduleNode != null) {
                String access = moduleNode.path("access").asText("");
                if ("NONE".equalsIgnoreCase(access) || "OFF".equalsIgnoreCase(access)) {
                    log.warn("Access DENIED for path={} (module={}) due to access={}", path, moduleKey, access);
                    return true; // Bị CẤM!
                }
            }
        } catch (Exception e) {
            log.error("Error parsing permissions JSON for path={}", path, e);
        }

        return false;
    }

    private String resolveModuleKey(String path) {
        // Bỏ qua các endpoint cấp User (không thuộc phạm vi phân quyền Module của Tenant)
        if (path.equals("/api/v1/tenant") || path.startsWith("/api/v1/tenant/user/")) {
            return null;
        }
        if (path.equals("/api/v1/member") || path.startsWith("/api/v1/member/user/")) {
            return null;
        }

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
