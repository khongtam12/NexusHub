package iuh.fit.apigateway.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.PathContainer;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

@Component
public class AuthorizationFilter implements WebFilter {

    private static final Logger log = LoggerFactory.getLogger(AuthorizationFilter.class);

    private final ReactiveStringRedisTemplate redisTemplate;
    private final WebClient webClient;
    private final WebClient workspaceWebClient;
    private final ObjectMapper objectMapper;

    private static final Map<String, String> PATH_MODULE_MAP = Map.ofEntries(
            Map.entry("/api/v1/tenant", "settings"),
            Map.entry("/api/v1/member", "inbox"),
            Map.entry("/api/v1/reports", "reports"),
            Map.entry("/api/v1/knowledge", "knowledge"),
            Map.entry("/api/v1/fin-ai", "automation"),
            Map.entry("/api/v1/automation", "automation"),
            Map.entry("/api/v1/outbound", "outbound"),
            Map.entry("/api/v1/operator", "operator"),
            Map.entry("/api/v1/data", "data_security"),
            Map.entry("/api/v1/contacts", "data_security"),
            Map.entry("/api/v1/companies", "data_security"),
            Map.entry("/api/v1/segments", "data_security"),
            Map.entry("/api/v1/tags", "data_security"),
            Map.entry("/api/v1/attribute-definitions", "data_security"),
            Map.entry("/api/v1/storage", "data_security"),
            Map.entry("/api/v1/conversations", "inbox"),
            Map.entry("/api/v1/team-inboxes", "inbox"),
            Map.entry("/api/v1/inboxes", "inbox"),
            Map.entry("/api/v1/messages", "inbox"),
            Map.entry("/api/v1/notifications", "inbox"),
            Map.entry("/api/v1/email", "inbox"),
            Map.entry("/api/v1/macros", "inbox"),
            Map.entry("/api/v1/sla-policies", "settings"),
            Map.entry("/api/v1/ticket-types", "inbox"),
            Map.entry("/api/v1/tickets", "inbox"),
            Map.entry("/api/v1/channels", "settings"),
            Map.entry("/api/v1/channel-settings", "settings"),
            Map.entry("/api/v1/mailboxes", "settings"));

    private static final java.util.List<String> TENANT_SCOPED_PATH_PREFIXES = java.util.List.of(
            "/api/v1/contacts", "/api/v1/conversations",
            "/api/v1/tags", "/api/v1/attribute-definitions",
            "/api/v1/companies", "/api/v1/segments",
            "/api/v1/channels", "/api/v1/fin-ai",
            "/api/v1/knowledge", "/api/v1/brands", "/api/v1/member",
            "/api/v1/reports", "/api/v1/outbound",
            "/api/v1/automation", "/api/v1/operator",
            "/api/v1/apps", "/api/v1/data",
            "/api/v1/team-inboxes", "/api/v1/inboxes",
            "/api/v1/messages", "/api/v1/notifications",
            "/api/v1/storage", "/api/v1/mailboxes",
            "/api/v1/email", "/api/v1/channel-settings", "/api/v1/macros",
            "/api/v1/sla-policies", "/api/v1/ticket-types", "/api/v1/tickets");

    private static final PathPatternParser PATH_PARSER = new PathPatternParser();

    private static final java.util.List<PathPattern> URL_TENANT_PATTERNS = Stream.of(
            "/api/v1/tenant/{tenantId}/settings",
            "/api/v1/tenant/{tenantId}/status",
            "/api/v1/tenant/{tenantId}/subscription/**",
            "/api/v1/tenant/{tenantId}/billing/**",
            "/api/v1/tenant/{tenantId}/ai-credits/**",
            "/api/v1/tenant/{tenantId}",
            "/api/v1/member/tenant/{tenantId}/**",
            "/api/v1/member/invitation/tenant/{tenantId}/**",
            "/api/v1/member/roles/tenant/{tenantId}/**",
            "/api/v1/team-inboxes/tenant/{tenantId}/**",
            "/api/v1/team-inboxes/{tenantId}/members/{memberId}",
            "/api/v1/notifications/tenant/{tenantId}/**",
            "/api/v1/channels/tenant/{channelType}/{tenantId}/**",
            "/api/v1/channels/tenant/{tenantId}/**",
            "/api/v1/channel-settings/{tenantId}/{channelType}/**")
            .map(PATH_PARSER::parse)
            .toList();

    private static final java.util.List<PathPattern> OWN_USER_PATTERNS = Stream.of(
            "/api/v1/tenant/user/{userId}",
            "/api/v1/member/user/{userId}")
            .map(PATH_PARSER::parse)
            .toList();

    private static final String TENANT_STATUS_CACHE_PREFIX = "tenant:status:";
    private static final Duration TENANT_STATUS_CACHE_TTL = Duration.ofSeconds(60);

    private static final String ADMIN_PATH_PREFIX = "/api/v1/admin";
    private static final java.util.regex.Pattern INTERNAL_PATH =
            java.util.regex.Pattern.compile("^/api/v1/[^/]+/internal(/.*)?$");

    private enum TenantLockEnforcementMode {
        OFF, SHADOW, ENFORCE
    }

    private enum RbacEnforcementMode {
        OFF, SHADOW, ENFORCE
    }

    private boolean isExemptFromTenantLockCheck(String path) {
        return path.equals("/api/v1/tenant") || path.startsWith("/api/v1/tenant/user/")
                || path.equals("/api/v1/member") || path.startsWith("/api/v1/member/user/");
    }

    private final TenantLockEnforcementMode enforcementMode;
    private final RbacEnforcementMode rbacEnforcementMode;
    private final String aiUsageGatewayToken;
    private final ActionPermissionRegistry actionPermissionRegistry = new ActionPermissionRegistry();

    public AuthorizationFilter(
            ReactiveStringRedisTemplate redisTemplate,
            WebClient.Builder webClientBuilder,
            @Value("${tenantmember.service.base-url:http://localhost:8083}") String membershipBaseUrl,
            @Value("${workspace.service.base-url:http://localhost:8082}") String workspaceBaseUrl,
            @Value("${tenant.lock-enforcement.mode:enforce}") String enforcementModeRaw,
            @Value("${rbac.enforcement.mode:shadow}") String rbacEnforcementModeRaw,
            @Value("${AI_USAGE_GATEWAY_TOKEN:}") String aiUsageGatewayToken) {
        this.redisTemplate = redisTemplate;
        this.webClient = webClientBuilder.baseUrl(membershipBaseUrl).build();
        this.workspaceWebClient = webClientBuilder.baseUrl(workspaceBaseUrl).build();
        this.objectMapper = new ObjectMapper();
        this.enforcementMode = parseEnforcementMode(enforcementModeRaw);
        this.rbacEnforcementMode = parseRbacEnforcementMode(rbacEnforcementModeRaw);
        this.aiUsageGatewayToken = aiUsageGatewayToken;
    }

    private static RbacEnforcementMode parseRbacEnforcementMode(String raw) {
        if (raw == null || raw.isBlank()) {
            return RbacEnforcementMode.SHADOW;
        }
        try {
            return RbacEnforcementMode.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException error) {
            log.warn("Invalid rbac.enforcement.mode='{}'. Using SHADOW.", raw);
            return RbacEnforcementMode.SHADOW;
        }
    }

    private static TenantLockEnforcementMode parseEnforcementMode(String raw) {
        if (raw == null || raw.isBlank()) {
            return TenantLockEnforcementMode.ENFORCE;
        }
        try {
            return TenantLockEnforcementMode.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            log.warn("Giá trị tenant.lock-enforcement.mode không hợp lệ: '{}'. Dùng ENFORCE (chặn tenant bị khoá).",
                    raw);
            return TenantLockEnforcementMode.ENFORCE;
        }
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String path = exchange.getRequest().getURI().getPath();
        if (INTERNAL_PATH.matcher(path).matches()) {
            exchange.getResponse().setStatusCode(HttpStatus.NOT_FOUND);
            return exchange.getResponse().setComplete();
        }
        if (path.startsWith(ADMIN_PATH_PREFIX)) {
            return chain.filter(exchange);
        }

        if (path.equals("/ws") || path.startsWith("/ws/")) {
            return chain.filter(exchange);
        }

        String headerTenantId = exchange.getRequest().getHeaders().getFirst("X-Tenant-Id");
        String urlTenantId = resolveUrlTenantId(path);

        String tenantId = urlTenantId != null ? urlTenantId : headerTenantId;
        boolean tenantScoped = (isTenantScopedPath(path) && !isTenantContextOptionalPath(path)) || urlTenantId != null;

        if (urlTenantId != null && headerTenantId != null && !urlTenantId.equals(headerTenantId)) {
            log.warn("Tenant mismatch giữa URL và header: url={}, header={}, path={}",
                    urlTenantId, headerTenantId, path);
            return writeErrorResponse(exchange, HttpStatus.FORBIDDEN, "TENANT_MISMATCH",
                    "The workspace in the request does not match.", Map.of());
        }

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
        if (isTenantAiUsagePath(path) && userId == null) {
            return writeErrorResponse(exchange, HttpStatus.UNAUTHORIZED, "AUTH_REQUIRED",
                    "Sign in to view AI usage.", Map.of());
        }

        String pathUserId = resolvePathUserId(path);
        if (pathUserId != null && userId != null && !pathUserId.equals(userId)) {
            log.warn("Rejecting lookup of another user's data: path={}, userId={}", path, userId);
            return writeErrorResponse(exchange, HttpStatus.FORBIDDEN, "PERMISSION_DENIED",
                    "You do not have permission to access this account.", Map.of());
        }

        if (tenantScoped && userId != null && tenantId == null) {
            log.warn("Rejecting tenant-scoped request without X-Tenant-Id: path={}, userId={}", path, userId);
            return writeErrorResponse(exchange, HttpStatus.FORBIDDEN, "TENANT_ID_REQUIRED",
                    "Select a workspace and try again.", Map.of());
        }

        if (isPublicPath(path) || userId == null || tenantId == null) {
            return chain.filter(exchange);
        }

        String cacheKey = "perm:" + tenantId + ":" + userId;

        Mono<String> permissionsMono = isTenantAiUsagePath(path)
                ? fetchPermissions(tenantId, userId).defaultIfEmpty("{}")
                : redisTemplate.opsForValue().get(cacheKey)
                .onErrorResume(e -> {
                    log.warn("Redis read error for key={}: {}. Falling back to DB.", cacheKey, e.getMessage());
                    return Mono.empty();
                })
                .switchIfEmpty(Mono.defer(() -> fetchAndCachePermissions(tenantId, userId, cacheKey)));

        if (!tenantScoped) {
            return evaluateNonTenantScopedPath(exchange, chain, path, tenantId, permissionsMono);
        }

        String statusCacheKey = TENANT_STATUS_CACHE_PREFIX + tenantId;
        Mono<String> statusMono = redisTemplate.opsForValue().get(statusCacheKey)
                .onErrorResume(e -> {
                    log.warn("Redis read error for key={}: {}. Falling back to DB.", statusCacheKey, e.getMessage());
                    return Mono.empty();
                })
                .switchIfEmpty(Mono.defer(() -> fetchAndCacheTenantStatus(tenantId, statusCacheKey)));

        return Mono.zip(permissionsMono, statusMono)
                .flatMap(tuple -> {
                    String jsonPermissions = tuple.getT1();
                    String tenantStatus = tuple.getT2();

                    if (!"ACTIVE".equals(tenantStatus)) {
                        log.warn("Blocking request to non-active tenant: path={}, tenantId={}, status={}",
                                path, tenantId, tenantStatus);
                        return writeTenantLockedResponse(exchange);
                    }

                    boolean isMember = jsonPermissions != null && !jsonPermissions.isBlank()
                            && !jsonPermissions.equals("{}");
                    if (!isMember) {
                        log.warn("Blocking non-member tenant-scoped request: path={}, tenantId={}, userId={}",
                                path, tenantId, userId);
                        return writeErrorResponse(exchange, HttpStatus.FORBIDDEN, "TENANT_MEMBERSHIP_REQUIRED",
                                "You do not have access to this workspace.", Map.of());
                    }
                    exchange.getAttributes().put(
                            GatewayRateLimitFilter.VERIFIED_WORKSPACE_MEMBER,
                            new GatewayRateLimitFilter.WorkspaceMember(tenantId, userId));
                    return evaluateModulePermission(exchange, chain, path, jsonPermissions, tenantId, userId);
                })
                .onErrorResume(e -> {
                    log.error("Unhandled error in AuthorizationFilter for path={}: {}", path, e.getMessage(), e);
                    return writeErrorResponse(exchange, HttpStatus.SERVICE_UNAVAILABLE, "AUTHORIZATION_UNAVAILABLE",
                            "Workspace access cannot be checked right now. Please try again.", Map.of());
                });
    }

    private Mono<Void> evaluateNonTenantScopedPath(ServerWebExchange exchange, WebFilterChain chain,
            String path, String tenantId, Mono<String> permissionsMono) {
        if (enforcementMode == TenantLockEnforcementMode.OFF || isExemptFromTenantLockCheck(path)) {
            return evaluatePermissionOnly(exchange, chain, path, tenantId, permissionsMono);
        }

        String statusCacheKey = TENANT_STATUS_CACHE_PREFIX + tenantId;
        Mono<String> statusMono = redisTemplate.opsForValue().get(statusCacheKey)
                .onErrorResume(e -> {
                    log.warn("Redis read error for key={}: {}. Falling back to DB.", statusCacheKey, e.getMessage());
                    return Mono.empty();
                })
                .switchIfEmpty(Mono.defer(() -> fetchAndCacheTenantStatus(tenantId, statusCacheKey)));

        return statusMono
                .flatMap(tenantStatus -> {
                    if (!"ACTIVE".equals(tenantStatus)) {
                        if (enforcementMode == TenantLockEnforcementMode.ENFORCE) {
                            log.warn(
                                    "Blocking non-tenant-scoped request to locked tenant: path={}, tenantId={}, status={}",
                                    path, tenantId, tenantStatus);
                            return writeTenantLockedResponse(exchange);
                        }
                        log.warn(
                                "[SHADOW] Would block request to locked tenant (not enforced): path={}, tenantId={}, status={}",
                                path, tenantId, tenantStatus);
                    }
                    return evaluatePermissionOnly(exchange, chain, path, tenantId, permissionsMono);
                })
                .onErrorResume(e -> {
                    log.warn(
                            "Failed to check tenant status for non-tenant-scoped path (fail-open, not blocking): path={}, tenantId={}: {}",
                            path, tenantId, e.getMessage());
                    return evaluatePermissionOnly(exchange, chain, path, tenantId, permissionsMono);
                });
    }

    private Mono<Void> evaluatePermissionOnly(ServerWebExchange exchange, WebFilterChain chain,
            String path, String tenantId, Mono<String> permissionsMono) {
        return permissionsMono
                .flatMap(jsonPermissions -> evaluateModulePermission(exchange, chain, path, jsonPermissions, tenantId,
                        null))
                .onErrorResume(e -> {
                    log.error("Unhandled error in AuthorizationFilter for path={}: {}", path, e.getMessage(), e);
                    return chain.filter(exchange);
                });
    }

    private Mono<Void> writeTenantLockedResponse(ServerWebExchange exchange) {
        return writeErrorResponse(exchange, HttpStatus.FORBIDDEN, "TENANT_LOCKED",
                "This workspace is currently locked.", Map.of());
    }

    private Mono<Void> evaluateModulePermission(ServerWebExchange exchange, WebFilterChain chain,
            String path, String jsonPermissions, String tenantId, String userId) {
        if (!isTenantAiUsagePath(path) && isForbiddenPath(path, jsonPermissions)) {
            log.warn("Blocking forbidden request for path={}", path);
            return writeErrorResponse(exchange, HttpStatus.FORBIDDEN, "PERMISSION_DENIED",
                    "You do not have permission to perform this action.", Map.of());
        }

        String requiredPermission = actionPermissionRegistry
                .requiredPermission(exchange.getRequest().getMethod(), path)
                .orElse(null);
        if (requiredPermission != null && !hasActionPermission(jsonPermissions, requiredPermission)) {
            if (isTenantAiUsagePath(path) || isTenantAiTopupPath(path) || rbacEnforcementMode == RbacEnforcementMode.ENFORCE) {
                log.warn("RBAC denied request: method={}, path={}, tenantId={}, userId={}, permission={}",
                        exchange.getRequest().getMethod(), path, tenantId, userId, requiredPermission);
                return writePermissionDeniedResponse(exchange, requiredPermission);
            }
            if (rbacEnforcementMode == RbacEnforcementMode.SHADOW) {
                log.warn("[RBAC-SHADOW] Would deny request: method={}, path={}, tenantId={}, userId={}, permission={}",
                        exchange.getRequest().getMethod(), path, tenantId, userId, requiredPermission);
            }
        }

        if (isTenantAiUsagePath(path)) {
            if (aiUsageGatewayToken.isBlank()) {
                return writeErrorResponse(exchange, HttpStatus.SERVICE_UNAVAILABLE, "AI_USAGE_UNAVAILABLE",
                        "AI usage is temporarily unavailable.", Map.of());
            }
            return chain.filter(exchange.mutate().request(exchange.getRequest().mutate()
                    .headers(headers -> headers.set("X-AI-Usage-Gateway-Token", aiUsageGatewayToken))
                    .build()).build());
        }
        if (!requiresTrustedRoleHeader(path) || tenantId == null || userId == null) {
            return chain.filter(exchange);
        }

        // The gateway derives this value after it has verified membership. A role
        // received from the browser is deliberately discarded.
        return resolveMembershipRole(tenantId, userId)
                .flatMap(role -> chain.filter(withTrustedFinHeaders(exchange, userId, role)));
    }

    private static boolean isTenantAiUsagePath(String path) {
        return path.startsWith("/api/v1/fin-ai/usage/");
    }

    private static boolean isTenantAiTopupPath(String path) {
        return path.startsWith("/api/v1/tenant/") && path.contains("/ai-credits/");
    }

    private static boolean requiresTrustedRoleHeader(String path) {
        return path.startsWith("/api/v1/fin-ai")
                || path.startsWith("/api/v1/knowledge")
                || (path.startsWith("/api/v1/channels/") && path.contains("/widget-identity"));
    }

    private boolean hasActionPermission(String jsonPermissions, String permission) {
        if (jsonPermissions == null || jsonPermissions.isBlank() || "{}".equals(jsonPermissions)) {
            return false;
        }

        int separator = permission.indexOf(':');
        if (separator <= 0) {
            return false;
        }
        String permissionPrefix = permission.substring(0, separator);
        // Membership stores data:* permissions under data_security, not data.
        String moduleKey = "data".equals(permissionPrefix) ? "data_security" : permissionPrefix;

        try {
            JsonNode module = objectMapper.readTree(jsonPermissions).path(moduleKey);
            String access = module.path("access").asText("");
            if ("ALL".equalsIgnoreCase(access) || "FULL".equalsIgnoreCase(access)) {
                return true;
            }
            if (!"SOME".equalsIgnoreCase(access) || !module.path("granted").isArray()) {
                return false;
            }
            for (JsonNode granted : module.path("granted")) {
                if (permission.equals(granted.asText())) {
                    return true;
                }
            }
            return false;
        } catch (Exception error) {
            log.error("Unable to evaluate action permission={} due to malformed permission JSON", permission, error);
            return false;
        }
    }

    private Mono<Void> writePermissionDeniedResponse(ServerWebExchange exchange, String permission) {
        return writeErrorResponse(exchange, HttpStatus.FORBIDDEN, "PERMISSION_DENIED",
                "You do not have permission to perform this action.", Map.of("permission", permission));
    }

    private Mono<Void> writeErrorResponse(ServerWebExchange exchange, HttpStatus status, String code,
            String message, Map<String, String> details) {
        String traceId = UUID.randomUUID().toString();
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("code", code);
        payload.put("message", message);
        payload.put("traceId", traceId);
        payload.putAll(details);
        byte[] body;
        try {
            body = objectMapper.writeValueAsBytes(payload);
        } catch (Exception serializationError) {
            log.error("Unable to serialize gateway error response traceId={}", traceId, serializationError);
            body = ("{\"code\":\"INTERNAL_ERROR\",\"message\":\"An unexpected error occurred.\","
                    + "\"traceId\":\"" + traceId + "\"}").getBytes(StandardCharsets.UTF_8);
        }
        exchange.getResponse().setStatusCode(status);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        exchange.getResponse().getHeaders().set("X-Trace-Id", traceId);
        DataBuffer buffer = exchange.getResponse().bufferFactory().wrap(body);
        return exchange.getResponse().writeWith(Mono.just(buffer));
    }

    private ServerWebExchange withTrustedFinHeaders(ServerWebExchange exchange, String userId, String role) {
        ServerHttpRequest request = exchange.getRequest().mutate()
                .headers(headers -> {
                    headers.remove("X-User-Id");
                    headers.remove("X-User-Role");
                })
                .header("X-User-Id", userId)
                .header("X-User-Role", role)
                .build();
        return exchange.mutate().request(request).build();
    }

    private Mono<String> resolveMembershipRole(String tenantId, String userId) {
        String cacheKey = "member-role:" + tenantId + ":" + userId;
        return redisTemplate.opsForValue().get(cacheKey)
                .filter(role -> role != null && !role.isBlank())
                .switchIfEmpty(Mono.defer(() -> webClient.get()
                        .uri("/api/v1/member/tenant/{tenantId}/user/{userId}/detail", tenantId, userId)
                        .retrieve()
                        .bodyToMono(String.class)
                        .flatMap(body -> {
                            String role = extractMembershipRole(body);
                            if (role == null) {
                                return Mono.error(new IllegalStateException("Membership role is missing"));
                            }
                            return redisTemplate.opsForValue().set(cacheKey, role, Duration.ofMinutes(30))
                                    .onErrorResume(error -> Mono.just(true))
                                    .thenReturn(role);
                        })));
    }

    private String extractMembershipRole(String responseBody) {
        try {
            String role = objectMapper.readTree(responseBody).path("role").asText("").trim();
            return role.isBlank() ? null : role.toUpperCase(Locale.ROOT);
        } catch (Exception error) {
            return null;
        }
    }

    private boolean isTenantScopedPath(String path) {
        return TENANT_SCOPED_PATH_PREFIXES.stream().anyMatch(path::startsWith);
    }

    /**
     * These endpoints are authenticated by Spring Security but establish or
     * discover tenant context themselves, so they cannot require X-Tenant-Id.
     */
    private boolean isTenantContextOptionalPath(String path) {
        return path.equals("/api/v1/tenant")
                || path.startsWith("/api/v1/tenant/user/")
                || path.equals("/api/v1/member")
                || path.startsWith("/api/v1/member/user/")
                || path.equals("/api/v1/member/agent")
                || path.equals("/api/v1/member/invitation/accept")
                || (path.startsWith("/api/v1/mailboxes/oauth/") && path.endsWith("/callback"));
    }

    private String resolveUrlTenantId(String path) {
        PathContainer container = PathContainer.parsePath(path);
        for (PathPattern pattern : URL_TENANT_PATTERNS) {
            PathPattern.PathMatchInfo info = pattern.matchAndExtract(container);
            if (info != null) {
                return info.getUriVariables().get("tenantId");
            }
        }
        return null;
    }

    private String resolvePathUserId(String path) {
        PathContainer container = PathContainer.parsePath(path);
        for (PathPattern pattern : OWN_USER_PATTERNS) {
            PathPattern.PathMatchInfo info = pattern.matchAndExtract(container);
            if (info != null) {
                return info.getUriVariables().get("userId");
            }
        }
        return null;
    }

    private Mono<String> fetchPermissions(String tenantId, String userId) {
        return webClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/api/v1/member/permissions/user")
                        .queryParam("tenantId", tenantId)
                        .queryParam("userId", userId)
                        .build())
                .retrieve()
                .bodyToMono(String.class);
    }

    private Mono<String> fetchAndCachePermissions(String tenantId, String userId, String cacheKey) {
        return fetchPermissions(tenantId, userId)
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

    private Mono<String> fetchAndCacheTenantStatus(String tenantId, String cacheKey) {
        return workspaceWebClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/api/v1/tenant/{tenantId}/status")
                        .build(tenantId))
                .retrieve()
                .bodyToMono(String.class)
                .flatMap(body -> {
                    String status = extractTenantStatus(body);
                    if (status == null) {
                        return Mono.error(new IllegalStateException(
                                "Không đọc được trạng thái tenant từ workspace-service: " + body));
                    }
                    return redisTemplate.opsForValue()
                            .set(cacheKey, status, TENANT_STATUS_CACHE_TTL)
                            .onErrorResume(err -> {
                                log.warn("Failed to set Redis cache for key={}: {}", cacheKey, err.getMessage());
                                return Mono.just(true);
                            })
                            .thenReturn(status);
                })
                .onErrorResume(e -> {
                    log.warn("Failed to fetch tenant status from workspace-service for tenantId={}: {}",
                            tenantId, e.getMessage());
                    return Mono.error(e);
                });
    }

    private String extractTenantStatus(String responseBody) {
        try {
            return objectMapper.readTree(responseBody).path("status").asText(null);
        } catch (Exception e) {
            return null;
        }
    }

    private boolean isPublicPath(String path) {
        return path.startsWith("/api/v1/auth") ||
                path.startsWith("/api/v1/member/invitation/accept") ||
                path.startsWith("/api/v1/permissions") ||
                path.equals("/api/v1/subscription/plans");
    }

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
                    return true;
                }
            }
        } catch (Exception e) {
            log.error("Error parsing permissions JSON for path={}", path, e);
        }

        return false;
    }

    private String resolveModuleKey(String path) {
        if (path.equals("/api/v1/tenant") || path.startsWith("/api/v1/tenant/user/")) {
            return null;
        }
        if (path.equals("/api/v1/member") || path.startsWith("/api/v1/member/user/")) {
            return null;
        }
        if (path.startsWith("/api/v1/knowledge/media/")) {
            return null;
        }
        if (path.startsWith("/api/v1/knowledge/ai/copilot")
                || path.startsWith("/api/v1/conversations/copilot")
                || path.contains("/copilot/")) {
            return "copilot";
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
