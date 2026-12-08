package iuh.fit.apigateway.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

class GatewayRateLimitFilterTest {
    private static final String LOGIN = "/api/v1/auth/login";
    private static final String OTP = "/api/v1/auth/resend-otp";
    private static final String RUN = "/api/v1/fin-ai/test-lab/runs";
    private static final String JOB = "/api/v1/fin-ai/knowledge-generations/resync";
    private final ReactiveStringRedisTemplate redis = mock(ReactiveStringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final RedisScript<List<Long>> script = mock(RedisScript.class);
    private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
    private final GatewayRateLimitFilter filter = new GatewayRateLimitFilter(
            redis, script, metrics, "127.0.0.1", "none", "1,30,3", "1,5,5", "1,8,1", "1,30,30");
    private final AtomicInteger routed = new AtomicInteger();

    @Test
    void onlyTrustsSingleLiteralClientIpFromAnAllowlistedPeer() {
        var direct = exchange(HttpMethod.POST, LOGIN, "192.0.2.1");
        var untrusted = MockServerWebExchange.from(MockServerHttpRequest.post(LOGIN)
                .remoteAddress(new InetSocketAddress("192.0.2.1", 10000))
                .header("X-Real-IP", "198.51.100.1").header("X-Forwarded-For", "198.51.100.2"));
        var trusted = MockServerWebExchange.from(MockServerHttpRequest.post(LOGIN)
                .remoteAddress(new InetSocketAddress("127.0.0.1", 10000))
                .header("X-Real-IP", "198.51.100.1").header("X-Forwarded-For", "198.51.100.2"));
        var ambiguous = MockServerWebExchange.from(MockServerHttpRequest.post(LOGIN)
                .remoteAddress(new InetSocketAddress("127.0.0.1", 10000))
                .header("X-Real-IP", "198.51.100.1", "198.51.100.2"));

        assertThat(filter.clientIp(untrusted)).isEqualTo(filter.clientIp(direct));
        assertThat(filter.clientIp(trusted))
                .isEqualTo(filter.clientIp(exchange(HttpMethod.POST, LOGIN, "198.51.100.1")));
        assertThat(filter.clientIp(ambiguous)).isNull();
        assertThat(filter.clientIp(exchange(HttpMethod.POST, LOGIN, "127.0.0.1"))).isNull();
    }

    @Test
    void sendsJson429AndRetryAfterWithoutRouting() {
        when(redis.execute(eq(script), anyList(), eq(List.of("1", "5", "", "5"))))
                .thenReturn(Flux.just(List.of(0L, 2L)));
        var exchange = exchange(HttpMethod.POST, OTP, "192.0.2.1");
        run(exchange);

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(exchange.getResponse().getHeaders().getFirst("Retry-After")).isEqualTo("3");
        assertThat(exchange.getResponse().getHeaders().getFirst("X-RateLimit-Remaining")).isEqualTo("0");
        assertThat(exchange.getResponse().getBodyAsString().block()).contains("RATE_LIMIT_EXCEEDED", "traceId");
        assertThat(metrics.counter("gateway.rate.limit.requests", "policy", "otp", "decision", "limited").count())
                .isEqualTo(1.0);
        assertThat(routed.get()).isZero();
    }

    @Test
    void forwardsAnAllowedRequestExactlyOnceAndDoesNotSwallowDownstreamErrors() {
        when(redis.execute(eq(script), anyList(), anyList())).thenReturn(Flux.just(List.of(1L, 27L)));
        var accepted = exchange(HttpMethod.POST, LOGIN, "192.0.2.1");
        run(accepted);
        assertThat(accepted.getResponse().getHeaders().getFirst("X-RateLimit-Remaining")).isEqualTo("9");
        assertThat(routed.get()).isEqualTo(1);

        var downstream = new IllegalStateException("downstream");
        reactor.test.StepVerifier.create(filter.filter(exchange(HttpMethod.POST, LOGIN, "192.0.2.1"),
                ignored -> Mono.error(downstream)))
                .expectErrorMatches(error -> error == downstream).verify();
    }

    @Test
    void rejectsProtectedAiWithoutVerifiedMembershipAndFailsClosedOnRedisError() {
        var missing = MockServerWebExchange.from(MockServerHttpRequest.post(RUN)
                .header("X-Tenant-Id", "tenant").header("X-User-Id", "user"));
        run(missing);
        assertThat(missing.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verifyNoInteractions(redis);

        when(redis.execute(eq(script), anyList(), anyList())).thenReturn(Flux.error(new IllegalStateException()));
        var failure = memberExchange(RUN, "tenant", "user");
        run(failure);
        assertThat(failure.getResponse().getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(failure.getResponse().getBodyAsString().block()).contains("RATE_LIMIT_UNAVAILABLE");
        assertThat(routed.get()).isZero();
    }

    @Test
    void usesSeparateBucketsForPoliciesAndScopes() {
        List<String> keys = new ArrayList<>();
        when(redis.execute(eq(script), anyList(), anyList())).thenAnswer(invocation -> {
            List<String> scriptKeys = invocation.getArgument(1);
            keys.add(scriptKeys.get(0));
            return Flux.just(List.of(1L, 0L));
        });
        run(exchange(HttpMethod.POST, LOGIN, "192.0.2.1"));
        run(exchange(HttpMethod.POST, OTP, "192.0.2.1"));
        run(memberExchange(RUN, "a", "user"));
        run(memberExchange(RUN, "b", "user"));
        run(memberExchange(RUN, "a", "other"));
        run(memberExchange(JOB, "a", "user"));
        run(memberExchange(JOB, "a", "other"));

        assertThat(keys.subList(0, 6)).doesNotHaveDuplicates();
        assertThat(keys.get(6)).isEqualTo(keys.get(5));
        assertThat(routed.get()).isEqualTo(7);
    }

    @Test
    void leavesReadPreflightFeedbackAndPublicWidgetUntouched() {
        run(exchange(HttpMethod.GET, "/api/v1/fin-ai/deployment", "192.0.2.1"));
        run(exchange(HttpMethod.GET, "/api/v1/auth/me", "192.0.2.1"));
        run(exchange(HttpMethod.OPTIONS, LOGIN, "192.0.2.1"));
        run(exchange(HttpMethod.POST, RUN + "/id/feedback", "192.0.2.1"));
        run(exchange(HttpMethod.POST, "/api/v1/public/widget/messages", "192.0.2.1"));
        verifyNoInteractions(redis);
        assertThat(routed.get()).isEqualTo(5);
    }

    private static MockServerWebExchange exchange(HttpMethod method, String path, String ip) {
        return MockServerWebExchange.from(MockServerHttpRequest.method(method, path)
                .remoteAddress(new InetSocketAddress(ip, 10000)));
    }

    private static MockServerWebExchange memberExchange(String path, String tenant, String user) {
        var exchange = exchange(HttpMethod.POST, path, "192.0.2.1");
        exchange.getAttributes().put(GatewayRateLimitFilter.VERIFIED_WORKSPACE_MEMBER,
                new GatewayRateLimitFilter.WorkspaceMember(tenant, user));
        return exchange;
    }

    private void run(MockServerWebExchange exchange) {
        filter.filter(exchange, ignored -> {
            routed.incrementAndGet();
            return Mono.empty();
        }).block(Duration.ofSeconds(2));
    }
}
