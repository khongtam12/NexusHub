package iuh.fit.apigateway.config;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSObject;
import com.nimbusds.jose.Payload;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tenant bị khoá phải chặn được ở gateway cho mọi API tenant-scoped, với body phân biệt được
 * "workspace bị khoá" khỏi "không đủ quyền".
 *
 * Cùng kỹ thuật giả lập Redis với TenantUrlScopeTest (mock toàn bộ ReactiveStringRedisTemplate,
 * seed cache trực tiếp) — lý do tương tự: test tất định, không phụ thuộc membership-service/
 * workspace-service thật đang chạy.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class TenantLockEnforcementTest {

    private static final String SIGNER_KEY =
            "test-signer-key-must-be-at-least-64-bytes-long-for-hs512-algorithm-padding";
    private static final String USER_ID = "member-user-id";
    private static final String LOCKED_TENANT = "tenant-locked";
    private static final String ACTIVE_TENANT = "tenant-active";
    private static final String MEMBER_PERMISSIONS = "{\"settings\":{\"access\":\"ALL\"}}";

    /** Toàn bộ prefix tenant-scoped hiện có + hai route {tenantId} trên URL — không được bỏ
     * sót route nào khi kiểm tra tenant bị khoá (test hồi quy toàn diện). */
    private static final List<String> ALL_TENANT_SCOPED_PATHS = List.of(
            "/api/v1/contacts",
            "/api/v1/conversations",
            "/api/v1/tags",
            "/api/v1/attribute-definitions",
            "/api/v1/companies",
            "/api/v1/segments",
            "/api/v1/channels");

    @Autowired
    private WebTestClient webTestClient;

    @MockBean
    private ReactiveStringRedisTemplate redisTemplate;

    private final Map<String, String> cache = new HashMap<>();

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        cache.clear();

        ReactiveValueOperations<String, String> valueOps = mock(ReactiveValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(any())).thenAnswer(invocation -> {
            Object cacheKey = invocation.getArgument(0, Object.class);
            String value = cache.get(cacheKey.toString());
            return value == null ? Mono.empty() : Mono.just(value);
        });
        when(valueOps.set(any(), any(), any(Duration.class))).thenReturn(Mono.just(true));

        cache.put("perm:" + LOCKED_TENANT + ":" + USER_ID, MEMBER_PERMISSIONS);
        cache.put("perm:" + ACTIVE_TENANT + ":" + USER_ID, MEMBER_PERMISSIONS);
        cache.put("tenant:status:" + LOCKED_TENANT, "SUSPENDED");
        cache.put("tenant:status:" + ACTIVE_TENANT, "ACTIVE");
    }

    @Test
    void lockedTenantBlocksEveryTenantScopedPathWithADistinctBody() {
        for (String prefix : ALL_TENANT_SCOPED_PATHS) {
            WebTestClient.ResponseSpec response = get(prefix, LOCKED_TENANT).exchange();

            response.expectStatus().isForbidden();
            response.expectBody(String.class).value(body ->
                    assertThat(body)
                            .as("path=%s phải phân biệt được với lỗi thiếu quyền thường", prefix)
                            .contains("TENANT_LOCKED"));
        }
    }

    @Test
    void lockedTenantBlocksUrlTenantScopedRoutesToo() {
        assertForbiddenWithLockedBody(get("/api/v1/tenant/" + LOCKED_TENANT + "/settings", LOCKED_TENANT));
        assertForbiddenWithLockedBody(get("/api/v1/tenant/" + LOCKED_TENANT + "/status", LOCKED_TENANT));
        assertForbiddenWithLockedBody(get("/api/v1/tenant/" + LOCKED_TENANT, LOCKED_TENANT));
    }

    @Test
    void activeTenantIsUnaffectedByAnotherTenantBeingLocked() {
        for (String prefix : ALL_TENANT_SCOPED_PATHS) {
            HttpStatus status = statusOf(get(prefix, ACTIVE_TENANT));
            assertThat(status).as("path=%s không được bị chặn vì tenant KHÁC bị khoá", prefix)
                    .isNotEqualTo(HttpStatus.FORBIDDEN);
        }
    }

    @Test
    void ordinaryForbiddenDoesNotCarryTheLockedMarker() {
        // Không phải thành viên (permissions rỗng) trên tenant ACTIVE -> vẫn 403, nhưng KHÔNG
        // được mang nhãn TENANT_LOCKED — hai loại 403 phải phân biệt được.
        cache.put("perm:" + ACTIVE_TENANT + ":" + USER_ID, "{}");

        WebTestClient.ResponseSpec response = get("/api/v1/contacts", ACTIVE_TENANT).exchange();
        response.expectStatus().isForbidden();
        response.expectBody(String.class).value(body ->
                assertThat(body == null ? "" : body).doesNotContain("TENANT_LOCKED"));
    }

    @Test
    void userTenantListEndpointIsNeverBlockedByTenantLockCheck() {
        // GET /api/v1/tenant/user/{userId} không tenant-scoped theo prefix hay theo {tenantId}
        // trên URL -> không được đi qua logic khoá tenant dù cache trạng thái rỗng hoàn toàn
        // (không seed gì cho path này). Tenant bị khoá vẫn phải hiện trong danh sách này.
        HttpStatus status = statusOf(get("/api/v1/tenant/user/" + USER_ID, null));
        assertThat(status).isNotEqualTo(HttpStatus.FORBIDDEN);
    }

    private void assertForbiddenWithLockedBody(WebTestClient.RequestHeadersSpec<?> spec) {
        WebTestClient.ResponseSpec response = spec.exchange();
        response.expectStatus().isForbidden();
        response.expectBody(String.class).value(body -> assertThat(body).contains("TENANT_LOCKED"));
    }

    private WebTestClient.RequestHeadersSpec<?> get(String path, String tenantHeader) {
        WebTestClient.RequestHeadersSpec<?> spec = webTestClient.get()
                .uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token());
        if (tenantHeader != null) {
            spec = spec.header("X-Tenant-Id", tenantHeader);
        }
        return spec;
    }

    private HttpStatus statusOf(WebTestClient.RequestHeadersSpec<?> spec) {
        return HttpStatus.valueOf(spec.exchange()
                .returnResult(Void.class)
                .getStatus()
                .value());
    }

    private String token() {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(USER_ID)
                .issuer("nexushub")
                .issueTime(new Date())
                .expirationTime(Date.from(Instant.now().plus(15, ChronoUnit.MINUTES)))
                .jwtID(UUID.randomUUID().toString())
                .claim("userId", USER_ID)
                .claim("email", "member@nexushub.test")
                .claim("scope", "USER")
                .build();
        try {
            JWSObject jwsObject = new JWSObject(
                    new JWSHeader(JWSAlgorithm.HS512), new Payload(claims.toJSONObject()));
            jwsObject.sign(new MACSigner(SIGNER_KEY.getBytes()));
            return jwsObject.serialize();
        } catch (Exception e) {
            throw new IllegalStateException("Không sinh được token test", e);
        }
    }
}
