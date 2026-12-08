package iuh.fit.apigateway.config;

import io.micrometer.core.instrument.MeterRegistry;
import io.netty.util.NetUtil;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.PathContainer;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import reactor.core.publisher.Mono;

@Component
@ConditionalOnProperty(name = "gateway.rate-limit.enabled", havingValue = "true")
final class GatewayRateLimitFilter implements GlobalFilter, Ordered {
    static final String VERIFIED_WORKSPACE_MEMBER = GatewayRateLimitFilter.class.getName() + ".workspaceMember";
    static final String REMAINING_HEADER = RedisRateLimiter.REMAINING_HEADER;
    private static final Duration REDIS_TIMEOUT = Duration.ofMillis(750);
    private static final Debit UNAVAILABLE = new Debit(false, -1);
    private static final String AUTH_PATH = "/api/v1/auth/";
    private static final String FIN_PATH = "/api/v1/fin-ai/";

    private final ReactiveStringRedisTemplate redis;
    private final RedisScript<List<Long>> script;
    private final MeterRegistry metrics;
    private final Set<String> trustedProxies;
    private final List<Policy> policies;

    GatewayRateLimitFilter(
            ReactiveStringRedisTemplate redis,
            @Qualifier(RedisRateLimiter.REDIS_SCRIPT_NAME) RedisScript<List<Long>> script,
            MeterRegistry metrics,
            @Value("${gateway.rate-limit.trusted-proxy-ips:}") String trustedProxyIps,
            @Value("${server.forward-headers-strategy:none}") String forwardingStrategy,
            @Value("${gateway.rate-limit.auth:1,30,3}") String auth,
            @Value("${gateway.rate-limit.otp:1,5,5}") String otp,
            @Value("${gateway.rate-limit.ai-preview:1,8,1}") String aiPreview,
            @Value("${gateway.rate-limit.ai-jobs:1,30,30}") String aiJobs) {
        if (!"none".equalsIgnoreCase(forwardingStrategy)) {
            throw new IllegalArgumentException("Gateway rate limiting requires server.forward-headers-strategy=none");
        }
        this.redis = redis;
        this.script = script;
        this.metrics = metrics;
        this.trustedProxies = Arrays.stream(trustedProxyIps.split(",", -1))
                .map(String::trim)
                .filter(ip -> !ip.isEmpty())
                .map(ip -> {
                    String normalized = literalIp(ip);
                    if (normalized == null) {
                        throw new IllegalArgumentException("Trusted proxy addresses must be IP literals");
                    }
                    return normalized;
                })
                .collect(Collectors.toUnmodifiableSet());
        this.policies = List.of(
                new Policy("auth", Scope.IP, auth, AUTH_PATH + "login", AUTH_PATH + "register",
                        AUTH_PATH + "google", AUTH_PATH + "verify-otp", AUTH_PATH + "reset-password"),
                new Policy("otp", Scope.IP, otp, AUTH_PATH + "forgot-password", AUTH_PATH + "resend-otp"),
                new Policy("ai-preview", Scope.MEMBER, aiPreview, FIN_PATH + "test-lab/runs",
                        FIN_PATH + "integrations/{integrationId}/test", FIN_PATH + "integrations/tools/{toolId}/test"),
                new Policy("ai-jobs", Scope.WORKSPACE, aiJobs, FIN_PATH + "test-lab/golden-cases/runs",
                        FIN_PATH + "knowledge-generations/resync", "/api/v1/knowledge/ai/gap-detection/run"));
    }

    @Override
    public int getOrder() {
        return -10; // After Security WebFilters, before routing downstream.
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        if (!HttpMethod.POST.equals(exchange.getRequest().getMethod())) {
            return chain.filter(exchange);
        }
        PathContainer path = exchange.getRequest().getPath().pathWithinApplication();
        Policy policy = policies.stream().filter(p -> p.matches(path)).findFirst().orElse(null);
        if (policy == null) {
            return chain.filter(exchange);
        }
        String identity;
        if (policy.scope() == Scope.IP) {
            identity = clientIp(exchange);
            if (identity == null) {
                return unavailable(exchange, policy);
            }
        } else {
            WorkspaceMember member = exchange.getAttribute(VERIFIED_WORKSPACE_MEMBER);
            if (member == null) {
                return SecurityErrorResponse.write(exchange, HttpStatus.FORBIDDEN);
            }
            identity = policy.scope() == Scope.WORKSPACE ? member.tenantId()
                    : member.tenantId() + ":" + member.userId();
        }
        return debit(policy, identity).flatMap(result -> {
            if (result.remaining() < 0) {
                return unavailable(exchange, policy);
            }
            HttpHeaders headers = exchange.getResponse().getHeaders();
            headers.set(REMAINING_HEADER, Long.toString(result.remaining() / policy.bucket().cost()));
            if (result.allowed()) {
                count(policy, "allowed");
                return chain.filter(exchange);
            }
            count(policy, "limited");
            headers.set(HttpHeaders.CACHE_CONTROL, "no-store");
            headers.set(HttpHeaders.RETRY_AFTER, Long.toString(policy.bucket().retryAfter(result.remaining())));
            return SecurityErrorResponse.write(exchange, HttpStatus.TOO_MANY_REQUESTS,
                    "RATE_LIMIT_EXCEEDED", "Too many requests. Please try again shortly.");
        });
    }

    private Mono<Debit> debit(Policy policy, String identity) {
        String prefix = "nexushub:gateway:rate:v1:{" + policy.name() + ":" + fingerprint(identity) + "}";
        List<String> keys = List.of(prefix + ":tokens", prefix + ":timestamp");
        return Mono.defer(() -> redis.execute(script, keys, policy.bucket().scriptArgs()).single())
                .map(values -> {
                    if (values.size() != 2 || (values.get(0) != 0L && values.get(0) != 1L)
                            || values.get(1) < 0 || values.get(1) > policy.bucket().capacity()) {
                        return UNAVAILABLE;
                    }
                    return new Debit(values.get(0) == 1L, values.get(1));
                })
                .timeout(REDIS_TIMEOUT)
                .onErrorReturn(UNAVAILABLE);
    }

    String clientIp(ServerWebExchange exchange) {
        InetSocketAddress remote = exchange.getRequest().getRemoteAddress();
        String peer = remote == null || remote.getAddress() == null
                ? null : literalIp(remote.getAddress().getHostAddress());
        if (peer == null || !trustedProxies.contains(peer)) {
            return peer;
        }
        // Only the exact configured last hop may assert the canonical client IP.
        List<String> values = exchange.getRequest().getHeaders().get("X-Real-IP");
        return values != null && values.size() == 1 ? literalIp(values.get(0)) : null;
    }

    private static String literalIp(String value) {
        byte[] bytes = NetUtil.createByteArrayFromIpAddressString(value);
        return bytes == null ? null : HexFormat.of().formatHex(bytes);
    }

    private static String fingerprint(String identity) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(identity.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required", e);
        }
    }

    private Mono<Void> unavailable(ServerWebExchange exchange, Policy policy) {
        count(policy, "unavailable");
        exchange.getResponse().getHeaders().set(HttpHeaders.CACHE_CONTROL, "no-store");
        return SecurityErrorResponse.write(exchange, HttpStatus.SERVICE_UNAVAILABLE,
                "RATE_LIMIT_UNAVAILABLE", "This request cannot be processed right now. Please try again shortly.");
    }

    private void count(Policy policy, String decision) {
        metrics.counter("gateway.rate.limit.requests", "policy", policy.name(), "decision", decision).increment();
    }

    record WorkspaceMember(String tenantId, String userId) {}

    private enum Scope { IP, MEMBER, WORKSPACE }

    private record Debit(boolean allowed, long remaining) {}

    private record Policy(String name, Scope scope, Bucket bucket, List<PathPattern> patterns) {
        Policy(String name, Scope scope, String budget, String... paths) {
            this(name, scope, Bucket.parse(name, budget), Arrays.stream(paths)
                    .flatMap(path -> Stream.of(path, path + "/"))
                    .map(PathPatternParser.defaultInstance::parse).toList());
        }

        boolean matches(PathContainer path) {
            return patterns.stream().anyMatch(pattern -> pattern.matches(path));
        }
    }

    private record Bucket(int rate, int capacity, int cost) {
        static Bucket parse(String policy, String budget) {
            try {
                int[] values = Arrays.stream(budget.split(",", -1)).map(String::trim)
                        .mapToInt(Integer::parseInt).toArray();
                if (values.length == 3 && values[0] > 0 && values[1] >= values[0]
                        && values[2] > 0 && values[2] <= values[1]) {
                    return new Bucket(values[0], values[1], values[2]);
                }
            } catch (NumberFormatException ignored) {
                // Report the policy name instead of echoing the supplied setting.
            }
            throw new IllegalArgumentException("Invalid rate limit budget for " + policy + " (rate,capacity,cost)");
        }

        List<String> scriptArgs() {
            return List.of(Integer.toString(rate), Integer.toString(capacity), "", Integer.toString(cost));
        }

        long retryAfter(long remaining) {
            return Math.max(1, (cost - remaining + rate - 1) / rate);
        }
    }
}
