package iuh.fit.apigateway.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AuthorizationFilterTest {

    private ReactiveStringRedisTemplate redisTemplate;
    private ReactiveValueOperations<String, String> valueOperations;
    private AuthorizationFilter filter;
    private AtomicBoolean chainCalled;
    private WebFilterChain chain;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = mock(ReactiveStringRedisTemplate.class);
        valueOperations = mock(ReactiveValueOperations.class);
        filter = new AuthorizationFilter(redisTemplate, WebClient.builder(), "http://localhost:8083", "http://localhost:8082", "enforce", "shadow");
        chainCalled = new AtomicBoolean(false);
        chain = exchange -> {
            chainCalled.set(true);
            return Mono.empty();
        };
    }

    @Test
    void internalServicePathsAreNeverExposedThroughTheGateway() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/v1/knowledge/internal/gap-suggestions/abc/merge")
                        .header("X-Tenant-Id", "tenant-1")
                        .build());

        filter.filter(withPrincipal(exchange, "user-1", "SCOPE_USER"), chain).block();

        assertThat(chainCalled).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        verifyNoInteractions(redisTemplate);
    }

    @Test
    void adminPathSkipsTenantPermissionLookupEntirely() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/admin/users")
                        .header("X-Tenant-Id", "tenant-1")
                        .build());

        filter.filter(withPrincipal(exchange, "admin-1", "SCOPE_SUPER_ADMIN"), chain).block();

        assertThat(chainCalled).isTrue();
        assertThat(exchange.getResponse().getStatusCode()).isNull();
        verifyNoInteractions(redisTemplate);
    }

    @Test
    void websocketSkipsHttpPermissionLookupAfterSecurityAuthentication() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/ws?userId=member-1&tenantId=tenant-1").build());

        filter.filter(withPrincipal(exchange, "user-1", "SCOPE_USER"), chain).block();

        assertThat(chainCalled).isTrue();
        assertThat(exchange.getResponse().getStatusCode()).isNull();
        verifyNoInteractions(redisTemplate);
    }

    @Test
    void platformAdminIsNotExemptFromTenantMembershipCheck() {
        cachedPermissions("{}");
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/contacts")
                        .header("X-Tenant-Id", "tenant-1")
                        .build());

        filter.filter(withPrincipal(exchange, "admin-1", "SCOPE_SUPER_ADMIN"), chain).block();

        assertThat(chainCalled).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void tenantMemberPassesThrough() {
        cachedPermissions("{\"inbox\":{\"access\":\"ALL\"}}");
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/contacts")
                        .header("X-Tenant-Id", "tenant-1")
                        .build());

        filter.filter(withPrincipal(exchange, "user-1", "SCOPE_USER"), chain).block();

        assertThat(chainCalled).isTrue();
        assertThat(exchange.getResponse().getStatusCode()).isNull();
    }

    @Test
    void tenantScopedRequestWithoutTenantHeaderIsRejected() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/conversations").build());

        filter.filter(withPrincipal(exchange, "user-1", "SCOPE_USER"), chain).block();

        assertThat(chainCalled).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void newlyScopedNotificationRequestWithoutTenantHeaderIsRejected() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/notifications/user/user-1").build());

        filter.filter(withPrincipal(exchange, "user-1", "SCOPE_USER"), chain).block();

        assertThat(chainCalled).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void rejectsTenantIdMismatchBetweenUrlAndTrustedHeader() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/member/tenant/tenant-b")
                        .header("X-Tenant-Id", "tenant-a")
                        .build());

        filter.filter(withPrincipal(exchange, "user-1", "SCOPE_USER"), chain).block();

        assertThat(chainCalled).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verifyNoInteractions(redisTemplate);
    }

    @Test
    void authenticatedOauthCallbackMayResolveTenantFromState() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/mailboxes/oauth/google/callback?code=x&state=y").build());

        filter.filter(withPrincipal(exchange, "user-1", "SCOPE_USER"), chain).block();

        assertThat(chainCalled).isTrue();
        assertThat(exchange.getResponse().getStatusCode()).isNull();
        verifyNoInteractions(redisTemplate);
    }

    @Test
    void deniesModuleTurnedOffForMember() {
        cachedPermissions("{\"knowledge\":{\"access\":\"NONE\"}}");
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/knowledge/articles")
                        .header("X-Tenant-Id", "tenant-1")
                        .build());

        filter.filter(withPrincipal(exchange, "user-1", "SCOPE_USER"), chain).block();

        assertThat(chainCalled).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void copilotRequestFromNonMemberIsRejected() {
        cachedPermissions("{}");
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/v1/knowledge/ai/copilot/suggest")
                        .header("X-Tenant-Id", "other-tenant")
                        .build());

        filter.filter(withPrincipal(exchange, "user-1", "SCOPE_USER"), chain).block();

        assertThat(chainCalled).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void copilotRequestFromMemberPassesThrough() {
        cachedPermissions("{\"knowledge\":{\"access\":\"ALL\"}}");
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/v1/knowledge/ai/copilot/suggest")
                        .header("X-Tenant-Id", "tenant-1")
                        .build());

        filter.filter(withPrincipal(exchange, "user-1", "SCOPE_USER"), chain).block();

        assertThat(chainCalled).isTrue();
        assertThat(exchange.getResponse().getStatusCode()).isNull();
    }

    @Test
    void brandRequestFromNonMemberIsRejected() {
        cachedPermissions("{}");
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/brands")
                        .header("X-Tenant-Id", "other-tenant")
                        .build());

        filter.filter(withPrincipal(exchange, "user-1", "SCOPE_USER"), chain).block();

        assertThat(chainCalled).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void brandRequestFromMemberWithoutSettingsAccessPassesThrough() {
        cachedPermissions("{\"settings\":{\"access\":\"NONE\"},\"inbox\":{\"access\":\"ALL\"}}");
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/brands")
                        .header("X-Tenant-Id", "tenant-1")
                        .build());

        filter.filter(withPrincipal(exchange, "user-1", "SCOPE_USER"), chain).block();

        assertThat(chainCalled).isTrue();
        assertThat(exchange.getResponse().getStatusCode()).isNull();
    }

    @Test
    void teamInboxUpdateFromNonMemberIsRejected() {
        cachedPermissions("{}");
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.patch("/api/v1/team-inboxes/inbox-1")
                        .header("X-Tenant-Id", "other-tenant")
                        .build());

        filter.filter(withPrincipal(exchange, "user-1", "SCOPE_USER"), chain).block();

        assertThat(chainCalled).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void teamInboxUpdateFromMemberPassesThrough() {
        cachedPermissions("{\"inbox\":{\"access\":\"ALL\"}}");
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.patch("/api/v1/team-inboxes/inbox-1")
                        .header("X-Tenant-Id", "tenant-1")
                        .build());

        filter.filter(withPrincipal(exchange, "user-1", "SCOPE_USER"), chain).block();

        assertThat(chainCalled).isTrue();
        assertThat(exchange.getResponse().getStatusCode()).isNull();
    }

    private void cachedPermissions(String json) {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get(startsWith("perm:"))).thenReturn(Mono.just(json));
        when(valueOperations.get(startsWith("tenant:status:"))).thenReturn(Mono.just("ACTIVE"));
    }

    private ServerWebExchange withPrincipal(ServerWebExchange exchange, String userId, String authority) {
        Authentication authentication = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority(authority)));
        return exchange.mutate().principal(Mono.just(authentication)).build();
    }
}
