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
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class TenantUrlScopeTest {

    private static final String SIGNER_KEY =
            "test-signer-key-must-be-at-least-64-bytes-long-for-hs512-algorithm-padding";

    private static final String USER_ID = "attacker-user-id";
    private static final String OWN_TENANT = "tenant-of-the-caller";
    private static final String VICTIM_TENANT = "tenant-of-someone-else";

    private static final String OWNER_PERMISSIONS = "{\"settings\":{\"access\":\"ALL\"}}";
    private static final String NOT_A_MEMBER = "{}";

    @Autowired
    private WebTestClient webTestClient;

    @MockBean
    private ReactiveStringRedisTemplate redisTemplate;

    private final Map<String, String> permissionsByCacheKey = new HashMap<>();

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        permissionsByCacheKey.clear();

        ReactiveValueOperations<String, String> valueOps = mock(ReactiveValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(any())).thenAnswer(invocation -> {
            Object cacheKey = invocation.getArgument(0, Object.class);
            String json = permissionsByCacheKey.get(cacheKey.toString());
            return json == null ? Mono.empty() : Mono.just(json);
        });
        when(valueOps.set(any(), any(), any(Duration.class))).thenReturn(Mono.just(true));

        givenTenantStatus(OWN_TENANT, "ACTIVE");
        givenTenantStatus(VICTIM_TENANT, "ACTIVE");
    }

    private void givenPermissions(String tenantId, String json) {
        permissionsByCacheKey.put("perm:" + tenantId + ":" + USER_ID, json);
    }

    private void givenTenantStatus(String tenantId, String status) {
        permissionsByCacheKey.put("tenant:status:" + tenantId, status);
    }

    @Test
    void memberOfTheTenantOnTheUrlIsAllowed() {
        givenPermissions(VICTIM_TENANT, OWNER_PERMISSIONS);

        assertNotForbidden(get("/api/v1/tenant/" + VICTIM_TENANT + "/settings", VICTIM_TENANT));
    }

    @Test
    void nonMemberIsBlockedEvenWhenTheHeaderPointsAtATenantTheyDoOwn() {

        givenPermissions(OWN_TENANT, OWNER_PERMISSIONS);
        givenPermissions(VICTIM_TENANT, NOT_A_MEMBER);

        assertForbidden(get("/api/v1/tenant/" + VICTIM_TENANT + "/settings", OWN_TENANT));
    }

    @Test
    void droppingTheTenantHeaderNoLongerSkipsTheCheck() {
        givenPermissions(VICTIM_TENANT, NOT_A_MEMBER);

        assertForbidden(get("/api/v1/tenant/" + VICTIM_TENANT + "/settings", null));
    }

    @Test
    void deletingSomeoneElsesWorkspaceIsBlocked() {
        givenPermissions(OWN_TENANT, OWNER_PERMISSIONS);
        givenPermissions(VICTIM_TENANT, NOT_A_MEMBER);

        assertForbidden(webTestClient.delete()
                .uri("/api/v1/tenant/" + VICTIM_TENANT + "?confirmName=whatever")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token())
                .header("X-Tenant-Id", OWN_TENANT));
    }

    @Test
    void updatingSomeoneElsesSettingsIsBlocked() {
        givenPermissions(OWN_TENANT, OWNER_PERMISSIONS);
        givenPermissions(VICTIM_TENANT, NOT_A_MEMBER);

        assertForbidden(webTestClient.put()
                .uri("/api/v1/tenant/" + VICTIM_TENANT + "/settings")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token())
                .header("X-Tenant-Id", OWN_TENANT)
                .bodyValue("{\"name\":\"renamed\"}"));
    }

    @Test
    void memberCreationIsNotAvailableThroughTheGateway() {
        givenPermissions(OWN_TENANT, OWNER_PERMISSIONS);

        assertForbidden(webTestClient.post()
                .uri("/api/v1/member")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token())
                .header("X-Tenant-Id", OWN_TENANT)
                .bodyValue("{\"tenantId\":\"" + VICTIM_TENANT + "\",\"userId\":\"" + USER_ID + "\"}"));
    }

    @Test
    void readingMembersOfSomeoneElsesWorkspaceIsBlocked() {
        givenPermissions(OWN_TENANT, OWNER_PERMISSIONS);
        givenPermissions(VICTIM_TENANT, NOT_A_MEMBER);

        assertForbidden(get("/api/v1/member/tenant/" + VICTIM_TENANT, OWN_TENANT));
        assertForbidden(get("/api/v1/member/tenant/" + VICTIM_TENANT + "/user/" + USER_ID + "/detail", OWN_TENANT));
        assertForbidden(get("/api/v1/member/invitation/tenant/" + VICTIM_TENANT + "/pending", OWN_TENANT));
        assertForbidden(get("/api/v1/member/roles/tenant/" + VICTIM_TENANT, OWN_TENANT));
    }

    @Test
    void creatingARoleInSomeoneElsesWorkspaceIsBlocked() {
        givenPermissions(OWN_TENANT, OWNER_PERMISSIONS);
        givenPermissions(VICTIM_TENANT, NOT_A_MEMBER);

        assertForbidden(webTestClient.post()
                .uri("/api/v1/member/roles/tenant/" + VICTIM_TENANT)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token())
                .header("X-Tenant-Id", OWN_TENANT)
                .bodyValue("{\"name\":\"role\"}"));
    }

    @Test
    void membersOfTheWorkspaceStillReadItsTeam() {
        givenPermissions(VICTIM_TENANT, OWNER_PERMISSIONS);
        givenTenantStatus(VICTIM_TENANT, "ACTIVE");

        assertNotForbidden(get("/api/v1/member/tenant/" + VICTIM_TENANT, VICTIM_TENANT));
    }

    @Test
    void routeWithAUserIdInTheSamePositionIsNotMistakenForATenantRoute() {
        givenPermissions(OWN_TENANT, OWNER_PERMISSIONS);

        assertNotForbidden(get("/api/v1/tenant/user/" + USER_ID, OWN_TENANT));
    }

    @Test
    void creatingATenantIsUnaffected() {
        givenPermissions(OWN_TENANT, OWNER_PERMISSIONS);

        assertNotForbidden(webTestClient.post()
                .uri("/api/v1/tenant")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token())
                .header("X-Tenant-Id", OWN_TENANT)
                .bodyValue("{\"name\":\"new workspace\"}"));
    }

    @Test
    void failsClosedWhenThePermissionSourceIsUnreachable() {
        assertThat(statusOf(get("/api/v1/tenant/" + VICTIM_TENANT + "/settings", OWN_TENANT)))
                .as("không đọc được quyền thì phải chặn, không được cho qua")
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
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

    private void assertForbidden(WebTestClient.RequestHeadersSpec<?> spec) {
        assertThat(statusOf(spec)).isEqualTo(HttpStatus.FORBIDDEN);
    }

    private void assertNotForbidden(WebTestClient.RequestHeadersSpec<?> spec) {
        assertThat(statusOf(spec)).isNotEqualTo(HttpStatus.FORBIDDEN);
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
                .claim("email", "caller@nexushub.test")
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
