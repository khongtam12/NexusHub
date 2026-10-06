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

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "tenant.lock-enforcement.mode=off")
@ActiveProfiles("test")
class TenantLockEnforcementOffModeTest {

    private static final String SIGNER_KEY =
            "test-signer-key-must-be-at-least-64-bytes-long-for-hs512-algorithm-padding";
    private static final String USER_ID = "member-user-id";
    private static final String LOCKED_TENANT = "tenant-locked-off";
    private static final String MEMBER_PERMISSIONS = "{\"knowledge\":{\"access\":\"ALL\"}}";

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
            String value = cache.get(invocation.getArgument(0, Object.class).toString());
            return value == null ? Mono.empty() : Mono.just(value);
        });
        when(valueOps.set(any(), any(), any(Duration.class))).thenReturn(Mono.just(true));

        cache.put("perm:" + LOCKED_TENANT + ":" + USER_ID, MEMBER_PERMISSIONS);
        cache.put("tenant:status:" + LOCKED_TENANT, "SUSPENDED");
    }

    @Test
    void offModeNeverBlocksAnyPathRegardlessOfTenantStatus() {
        List<String> newlyCoveredPaths = List.of(
                "/api/v1/knowledge/documents", "/api/v1/messages", "/api/v1/notifications");

        for (String path : newlyCoveredPaths) {
            WebTestClient.ResponseSpec response = webTestClient.get()
                    .uri(path)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token())
                    .header("X-Tenant-Id", LOCKED_TENANT)
                    .exchange();

            response.expectBody(String.class).value(body ->
                    assertThat(body == null ? "" : body).doesNotContain("TENANT_LOCKED"));
        }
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
            throw new IllegalStateException(e);
        }
    }
}
