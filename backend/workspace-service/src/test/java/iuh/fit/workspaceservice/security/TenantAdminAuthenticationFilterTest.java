package iuh.fit.workspaceservice.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSObject;
import com.nimbusds.jose.Payload;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import feign.FeignException;
import feign.Request;
import iuh.fit.workspaceservice.client.AdminActorClient;
import iuh.fit.workspaceservice.dto.internal.ActorResponse;
import iuh.fit.workspaceservice.dto.response.ApiResponse;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Không dùng Mockito: chưa có sẵn trên classpath test của workspace-service (chỉ có
 * spring-boot-starter-data-jpa-test/webmvc-test), và AdminActorClient là interface đơn giản
 * nên fake tay còn rõ ràng hơn thêm một dependency mới chỉ cho một file test.
 */
class TenantAdminAuthenticationFilterTest {

    private static final String SIGNER_KEY =
            "test-signer-key-must-be-at-least-64-bytes-long-for-hs512-algorithm-padding";

    @Test
    void allowsSuperAdminToReadAndWrite() throws Exception {
        ActorResponse actor = new ActorResponse("user-1", "super@nexushub.test", AdminSystemRole.SUPER_ADMIN);
        TenantAdminAuthenticationFilter filter =
                new TenantAdminAuthenticationFilter(SIGNER_KEY, FakeAdminActorClient.withActor(actor));

        MockHttpServletResponse readResponse = new MockHttpServletResponse();
        filter.doFilter(adminRequest("GET", token("user-1")), readResponse, new MockFilterChain());
        assertThat(readResponse.getStatus()).isEqualTo(200);

        MockHttpServletRequest writeRequest = adminRequest("POST", token("user-1"));
        MockHttpServletResponse writeResponse = new MockHttpServletResponse();
        filter.doFilter(writeRequest, writeResponse, new MockFilterChain());
        assertThat(writeResponse.getStatus()).isEqualTo(200);
        assertThat(writeRequest.getAttribute(TenantAdminAuthenticationFilter.ADMIN_ACTOR_ATTRIBUTE))
                .isEqualTo(new AdminActor("user-1", "super@nexushub.test", AdminSystemRole.SUPER_ADMIN));
    }

    @Test
    void allowsSupportAdminToReadButNotWrite() throws Exception {
        ActorResponse actor = new ActorResponse("user-2", "support@nexushub.test", AdminSystemRole.SUPPORT_ADMIN);
        TenantAdminAuthenticationFilter filter =
                new TenantAdminAuthenticationFilter(SIGNER_KEY, FakeAdminActorClient.withActor(actor));

        MockHttpServletResponse readResponse = new MockHttpServletResponse();
        filter.doFilter(adminRequest("GET", token("user-2")), readResponse, new MockFilterChain());
        assertThat(readResponse.getStatus()).isEqualTo(200);

        MockHttpServletResponse writeResponse = new MockHttpServletResponse();
        filter.doFilter(adminRequest("POST", token("user-2")), writeResponse, new MockFilterChain());
        assertThat(writeResponse.getStatus()).isEqualTo(403);
    }

    @Test
    void plainUserIsRejected() throws Exception {
        ActorResponse actor = new ActorResponse("user-3", "user@nexushub.test", AdminSystemRole.USER);
        TenantAdminAuthenticationFilter filter =
                new TenantAdminAuthenticationFilter(SIGNER_KEY, FakeAdminActorClient.withActor(actor));

        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(adminRequest("GET", token("user-3")), response, new MockFilterChain());
        assertThat(response.getStatus()).isEqualTo(403);
    }

    @Test
    void rejectsMissingToken() throws Exception {
        TenantAdminAuthenticationFilter filter = new TenantAdminAuthenticationFilter(
                SIGNER_KEY, FakeAdminActorClient.throwing(new RuntimeException("must not be called")));

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/admin/tenants");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void rejectsTokenSignedWithAnotherKey() throws Exception {
        TenantAdminAuthenticationFilter filter = new TenantAdminAuthenticationFilter(
                SIGNER_KEY, FakeAdminActorClient.throwing(new RuntimeException("must not be called")));

        String forged = token("user-1", "a-completely-different-signer-key-that-is-at-least-64-bytes-long!!");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(adminRequest("GET", forged), response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void rejectsExpiredToken() throws Exception {
        TenantAdminAuthenticationFilter filter = new TenantAdminAuthenticationFilter(
                SIGNER_KEY, FakeAdminActorClient.throwing(new RuntimeException("must not be called")));

        String expired = token("user-1", SIGNER_KEY, Instant.now().minus(1, ChronoUnit.MINUTES));
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(adminRequest("GET", expired), response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void rejectsWhenActorNoLongerActive() throws Exception {
        // Actor bị khoá/xoá ở identity-service sau khi token phát hành: AdminActorClient trả
        // 404 -> filter phải coi token vô hiệu dù chữ ký/hạn còn đúng.
        TenantAdminAuthenticationFilter filter =
                new TenantAdminAuthenticationFilter(SIGNER_KEY, FakeAdminActorClient.notFound());

        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(adminRequest("GET", token("user-1")), response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void rejectsWhenIdentityServiceIsUnreachable() throws Exception {
        // Hạ tầng lỗi phải fail-closed (từ chối), không fail-open.
        TenantAdminAuthenticationFilter filter = new TenantAdminAuthenticationFilter(
                SIGNER_KEY, FakeAdminActorClient.throwing(new RuntimeException("connect timed out")));

        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(adminRequest("GET", token("user-1")), response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void skipsNonTenantAdminPaths() throws Exception {
        TenantAdminAuthenticationFilter filter = new TenantAdminAuthenticationFilter(
                SIGNER_KEY, FakeAdminActorClient.throwing(new RuntimeException("must not be called")));

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/tenant/user/some-id");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(200);
    }

    private MockHttpServletRequest adminRequest(String method, String bearerToken) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/api/v1/admin/tenants/tenant-1");
        request.addHeader("Authorization", "Bearer " + bearerToken);
        return request;
    }

    private String token(String userId) {
        return token(userId, SIGNER_KEY, Instant.now().plus(15, ChronoUnit.MINUTES));
    }

    private String token(String userId, String key) {
        return token(userId, key, Instant.now().plus(15, ChronoUnit.MINUTES));
    }

    private String token(String userId, String key, Instant expiresAt) {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(userId)
                .issueTime(new Date())
                .expirationTime(Date.from(expiresAt))
                .jwtID(UUID.randomUUID().toString())
                .claim("userId", userId)
                .build();
        try {
            JWSObject jwsObject = new JWSObject(new JWSHeader(JWSAlgorithm.HS512), new Payload(claims.toJSONObject()));
            jwsObject.sign(new MACSigner(key.getBytes()));
            return jwsObject.serialize();
        } catch (Exception e) {
            throw new IllegalStateException("Không sinh được token test", e);
        }
    }

    private static final class FakeAdminActorClient implements AdminActorClient {
        private final ActorResponse actor;
        private final RuntimeException failure;

        private FakeAdminActorClient(ActorResponse actor, RuntimeException failure) {
            this.actor = actor;
            this.failure = failure;
        }

        static FakeAdminActorClient withActor(ActorResponse actor) {
            return new FakeAdminActorClient(actor, null);
        }

        static FakeAdminActorClient notFound() {
            Request request = Request.create(Request.HttpMethod.GET, "/internal/admin/actors/x",
                    Collections.emptyMap(), (byte[]) null, StandardCharsets.UTF_8);
            return new FakeAdminActorClient(null, new FeignException.NotFound("not found", request, null, null));
        }

        static FakeAdminActorClient throwing(RuntimeException failure) {
            return new FakeAdminActorClient(null, failure);
        }

        @Override
        public ApiResponse<ActorResponse> getActor(String userId) {
            if (failure != null) {
                throw failure;
            }
            return ApiResponse.success(actor);
        }
    }
}
