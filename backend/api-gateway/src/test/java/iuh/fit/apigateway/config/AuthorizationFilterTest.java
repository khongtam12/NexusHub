package iuh.fit.apigateway.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpMethod;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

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
        filter = new AuthorizationFilter(redisTemplate, WebClient.builder(), "http://localhost:8083", "http://localhost:8082", "enforce", "shadow", "test-ai-usage-token");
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
        assertThat(exchange.getResponse().getBodyAsString().block())
                .contains("\"code\":\"TENANT_MEMBERSHIP_REQUIRED\"", "\"message\":", "\"traceId\":");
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
        assertThat(exchange.getResponse().getBodyAsString().block())
                .contains("\"code\":\"TENANT_ID_REQUIRED\"", "\"message\":", "\"traceId\":");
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
                        .header("X-Trace-Id", "untrusted-value")
                        .build());

        filter.filter(withPrincipal(exchange, "user-1", "SCOPE_USER"), chain).block();

        assertThat(chainCalled).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(exchange.getResponse().getBodyAsString().block())
                .contains("\"code\":\"TENANT_MISMATCH\"", "\"traceId\":")
                .doesNotContain("untrusted-value");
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
        when(valueOperations.get(startsWith("member-role:"))).thenReturn(Mono.just("AGENT"));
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

    @Test
    void dataSecurityAllAllowsListsExportAndImport() {
        filter = new AuthorizationFilter(redisTemplate, WebClient.builder(), "http://localhost:8083", "http://localhost:8082", "enforce", "enforce", "test-ai-usage-token");
        cachedPermissions("{\"data_security\":{\"access\":\"ALL\"}}");

        assertDataRequest(HttpMethod.GET, "/api/v1/tags", true);
        assertDataRequest(HttpMethod.GET, "/api/v1/companies", true);
        assertDataRequest(HttpMethod.GET, "/api/v1/contacts/export", true);
        assertDataRequest(HttpMethod.POST, "/api/v1/contacts/batch", true);
    }

    @Test
    void dataSecuritySomeAllowsOnlyExplicitlyGrantedAction() {
        filter = new AuthorizationFilter(redisTemplate, WebClient.builder(), "http://localhost:8083", "http://localhost:8082", "enforce", "enforce", "test-ai-usage-token");
        cachedPermissions("{\"data_security\":{\"access\":\"SOME\",\"granted\":[\"data:access_lists\"]}}");

        assertDataRequest(HttpMethod.GET, "/api/v1/tags", true);
        assertDataRequest(HttpMethod.GET, "/api/v1/companies", true);
        assertDataRequest(HttpMethod.GET, "/api/v1/contacts/export", false);
        assertDataRequest(HttpMethod.POST, "/api/v1/contacts/batch", false);
    }

    @Test
    void dataSecurityNoneDeniesListsExportAndImport() {
        filter = new AuthorizationFilter(redisTemplate, WebClient.builder(), "http://localhost:8083", "http://localhost:8082", "enforce", "enforce", "test-ai-usage-token");
        cachedPermissions("{\"data_security\":{\"access\":\"NONE\"}}");

        assertDataRequest(HttpMethod.GET, "/api/v1/tags", false);
        assertDataRequest(HttpMethod.GET, "/api/v1/contacts/export", false);
        assertDataRequest(HttpMethod.POST, "/api/v1/contacts/batch", false);
    }

    @Test
    void dataSecuritySomeAllowsExplicitExportAndImportWithoutListAccess() {
        filter = new AuthorizationFilter(redisTemplate, WebClient.builder(), "http://localhost:8083", "http://localhost:8082", "enforce", "enforce", "test-ai-usage-token");
        cachedPermissions("{\"data_security\":{\"access\":\"SOME\",\"granted\":[\"data:export\",\"data:import\"]}}");

        assertDataRequest(HttpMethod.GET, "/api/v1/tags", false);
        assertDataRequest(HttpMethod.GET, "/api/v1/contacts/export", true);
        assertDataRequest(HttpMethod.POST, "/api/v1/contacts/batch", true);
    }

    @Test
    void generalWithoutMessengerAllowsBrandWritesButNotChannelRequests() {
        filter = new AuthorizationFilter(redisTemplate, WebClient.builder(), "http://localhost:8083",
                "http://localhost:8082", "enforce", "enforce", "test-ai-usage-token");
        cachedPermissions("""
                {"settings":{"access":"SOME","granted":["settings:general"]}}
                """);
        assertDataRequest(HttpMethod.POST, "/api/v1/brands", true);
        assertDataRequest(HttpMethod.PATCH, "/api/v1/brands/brand-1", true);
        assertDataRequest(HttpMethod.GET, "/api/v1/channels/tenant/tenant-1", false);
        assertDataRequest(HttpMethod.PUT, "/api/v1/channels/channel-1/brand", false);
        assertDataRequest(HttpMethod.POST, "/api/v1/channels/channel-1/telegram/brand-sync", false);
    }

    @Test
    void messengerPermissionAllowsChannelActionsButNotBrandMutations() {
        filter = new AuthorizationFilter(redisTemplate, WebClient.builder(), "http://localhost:8083",
                "http://localhost:8082", "enforce", "enforce", "test-ai-usage-token");
        cachedPermissions("""
                {"settings":{"access":"SOME","granted":["settings:messenger"]}}
                """);
        assertDataRequest(HttpMethod.POST, "/api/v1/brands", false);
        assertDataRequest(HttpMethod.PUT, "/api/v1/brands/brand-1/archive", false);
        assertDataRequest(HttpMethod.PUT, "/api/v1/channels/channel-1/brand", true);
        assertDataRequest(HttpMethod.POST, "/api/v1/channels/channel-1/telegram/brand-sync", true);
    }

    @Test
    void finDeploymentChannelReadDoesNotGrantChannelManagementOrFinDraftAccess() {
        filter = new AuthorizationFilter(redisTemplate, WebClient.builder(), "http://localhost:8083",
                "http://localhost:8082", "enforce", "enforce", "test-ai-usage-token");
        cachedPermissions("""
                {"automation":{"access":"SOME","granted":["automation:view_settings","automation:release_agent"]},
                 "settings":{"access":"NONE"}}
                """);
        when(valueOperations.get(startsWith("member-role:"))).thenReturn(Mono.just("CUSTOM"));
        assertDataRequest(HttpMethod.GET, "/api/v1/fin-ai/deployment", true);
        assertDataRequest(HttpMethod.GET, "/api/v1/fin-ai/deployment/channels", true);
        assertDataRequest(HttpMethod.PUT, "/api/v1/fin-ai/deployment", true);
        assertDataRequest(HttpMethod.GET, "/api/v1/channels/tenant/tenant-1", false);
        assertDataRequest(HttpMethod.GET, "/api/v1/fin-ai/prompt-versions", false);
        assertDataRequest(HttpMethod.GET, "/api/v1/fin-ai/test-lab/runs", false);
    }

    @Test
    void tenantMemberIsIsolatedAcrossTenantsAndBlockedImmediatelyAfterRevocation() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("tenant:status:tenant-a")).thenReturn(Mono.just("ACTIVE"));
        when(valueOperations.get("tenant:status:tenant-b")).thenReturn(Mono.just("ACTIVE"));
        // Member belongs to tenant-a, not tenant-b (empty permission map "{}" represents non-member/revoked)
        when(valueOperations.get("perm:tenant-a:user-1")).thenReturn(Mono.just("{\"inbox\":{\"access\":\"ALL\"}}"));
        when(valueOperations.get("perm:tenant-b:user-1")).thenReturn(Mono.just("{}"));

        // Allowed on tenant-a
        chainCalled.set(false);
        MockServerWebExchange tenantAExchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/conversations").header("X-Tenant-Id", "tenant-a").build());
        filter.filter(withPrincipal(tenantAExchange, "user-1", "SCOPE_USER"), chain).block();
        assertThat(chainCalled.get()).as("member of tenant-a can read tenant-a conversations").isTrue();

        // Blocked on tenant-b (cross-tenant isolation)
        chainCalled.set(false);
        MockServerWebExchange tenantBExchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/conversations").header("X-Tenant-Id", "tenant-b").build());
        filter.filter(withPrincipal(tenantBExchange, "user-1", "SCOPE_USER"), chain).block();
        assertThat(chainCalled.get()).as("member of tenant-a is blocked on tenant-b").isFalse();
        assertThat(tenantBExchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // After revocation & successful cache eviction on tenant-a, refreshed permissions are "{}" -> blocked immediately
        when(valueOperations.get("perm:tenant-a:user-1")).thenReturn(Mono.just("{}"));
        chainCalled.set(false);
        MockServerWebExchange revokedExchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/knowledge/contents/c1/original-file-url")
                        .header("X-Tenant-Id", "tenant-a").build());
        filter.filter(withPrincipal(revokedExchange, "user-1", "SCOPE_USER"), chain).block();
        assertThat(chainCalled.get()).as("revoked member with evicted cache is blocked immediately").isFalse();
        assertThat(revokedExchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void stalePermissionCacheRemainsEffectiveUntilTtlWhenRedisEvictionFails() {
        // Explicit contract: when MemberCacheEvictor fails to delete Redis keys, Gateway still trusts
        // cached perm:{tenantId}:{userId} until the 30-minute TTL expires.
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("tenant:status:tenant-a")).thenReturn(Mono.just("ACTIVE"));
        when(valueOperations.get("perm:tenant-a:user-1")).thenReturn(Mono.just("{\"inbox\":{\"access\":\"ALL\"}}"));

        chainCalled.set(false);
        MockServerWebExchange staleExchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/conversations").header("X-Tenant-Id", "tenant-a").build());
        filter.filter(withPrincipal(staleExchange, "user-1", "SCOPE_USER"), chain).block();
        assertThat(chainCalled.get())
                .as("stale cache entry passes until 30-minute TTL if Redis eviction failed")
                .isTrue();
    }

    @Test
    void aiUsageRequiresFreshTenantBillingPermissionEvenInShadowMode() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("tenant:status:tenant-a")).thenReturn(Mono.just("ACTIVE"));
        when(valueOperations.get("tenant:status:tenant-b")).thenReturn(Mono.just("ACTIVE"));
        AtomicReference<String> currentPermissions = new AtomicReference<>(
                "{\"settings\":{\"access\":\"SOME\",\"granted\":[\"settings:billing\"]},\"automation\":{\"access\":\"NONE\"}}");
        WebClient.Builder membership = WebClient.builder().exchangeFunction(request -> {
            String query = request.url().getRawQuery();
            String permissions = query.contains("tenantId=tenant-a") && query.contains("userId=user-1")
                    ? currentPermissions.get() : "{}";
            return Mono.just(ClientResponse.create(HttpStatus.OK)
                    .header("Content-Type", "text/plain").body(permissions).build());
        });
        filter = new AuthorizationFilter(redisTemplate, membership, "http://membership", "http://workspace",
                "enforce", "shadow", "test-ai-usage-token");

        MockServerWebExchange allowed = usageExchange("summary", "tenant-a");
        filter.filter(withPrincipal(allowed, "user-1", "SCOPE_USER"), exchange -> {
            chainCalled.set(true);
            assertThat(exchange.getRequest().getHeaders().get("X-AI-Usage-Gateway-Token"))
                    .containsExactly("test-ai-usage-token");
            return Mono.empty();
        }).block();
        assertThat(chainCalled).isTrue();

        chainCalled.set(false);
        MockServerWebExchange crossTenant = usageExchange("daily", "tenant-b");
        filter.filter(withPrincipal(crossTenant, "user-1", "SCOPE_USER"), chain).block();
        assertThat(crossTenant.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        for (String scope : List.of("SCOPE_SUPER_ADMIN", "SCOPE_SUPPORT_ADMIN")) {
            MockServerWebExchange platform = usageExchange("summary", "tenant-a");
            filter.filter(withPrincipal(platform, "admin-1", scope), chain).block();
            assertThat(platform.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }

        currentPermissions.set("{\"automation\":{\"access\":\"ALL\"}}");
        MockServerWebExchange noBilling = usageExchange("daily", "tenant-a");
        filter.filter(withPrincipal(noBilling, "user-1", "SCOPE_USER"), chain).block();
        assertThat(noBilling.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(chainCalled).isFalse();
    }

    private MockServerWebExchange usageExchange(String report, String tenantId) {
        return MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/fin-ai/usage/" + report)
                .header("X-Tenant-Id", tenantId).header("X-AI-Usage-Gateway-Token", "untrusted").build());
    }

    private void assertDataRequest(HttpMethod method, String path, boolean allowed) {
        chainCalled.set(false);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.method(method, path).header("X-Tenant-Id", "tenant-1").build());
        filter.filter(withPrincipal(exchange, "user-1", "SCOPE_USER"), chain).block();
        assertThat(chainCalled.get()).as("%s %s", method, path).isEqualTo(allowed);
        if (!allowed) {
            assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }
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
