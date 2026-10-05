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

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Xuyên cả chuỗi bảo mật thật của gateway: token còn hạn nhưng đã bị thu hồi phải nhận 401. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class RevokedSessionEndToEndTest {

    private static final String SIGNER_KEY =
            "test-signer-key-must-be-at-least-64-bytes-long-for-hs512-algorithm-padding";
    private static final String USER_ID = "revoked-user";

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
        when(valueOps.get(anyString())).thenAnswer(inv -> {
            String value = cache.get((String) inv.getArgument(0));
            return value == null ? Mono.empty() : Mono.just(value);
        });
    }

    @Test
    void aTokenIssuedBeforeTheRevocationMarkerIsRejectedOnAProductApi() {
        Instant issued = Instant.now().minusSeconds(120);
        cache.put("user:revoked-before:" + USER_ID, String.valueOf(Instant.now().getEpochSecond()));

        assertThat(statusOf("USER", "/api/v1/tenant/user/" + USER_ID, issued)).isEqualTo(401);
    }

    @Test
    void aTokenIssuedBeforeTheRevocationMarkerIsRejectedOnTheAdminApi() {
        Instant issued = Instant.now().minusSeconds(120);
        cache.put("user:revoked-before:" + USER_ID, String.valueOf(Instant.now().getEpochSecond()));

        assertThat(statusOf("SUPER_ADMIN", "/api/v1/admin/audit-logs", issued)).isEqualTo(401);
    }

    @Test
    void aFreshTokenIssuedAfterTheMarkerIsNotRejected() {
        cache.put("user:revoked-before:" + USER_ID, String.valueOf(Instant.now().minusSeconds(60).getEpochSecond()));

        assertThat(statusOf("USER", "/api/v1/tenant/user/" + USER_ID, Instant.now())).isNotEqualTo(401);
    }

    @Test
    void withoutAMarkerBehaviourIsUnchanged() {
        assertThat(statusOf("USER", "/api/v1/tenant/user/" + USER_ID, Instant.now().minusSeconds(120)))
                .isNotEqualTo(401);
    }

    private int statusOf(String scope, String path, Instant issuedAt) {
        return webTestClient.get()
                .uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(scope, issuedAt))
                .exchange()
                .returnResult(Void.class)
                .getStatus()
                .value();
    }

    private String token(String scope, Instant issuedAt) {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(USER_ID)
                .issuer("nexushub")
                .issueTime(Date.from(issuedAt))
                .expirationTime(Date.from(issuedAt.plus(15, ChronoUnit.MINUTES)))
                .jwtID(UUID.randomUUID().toString())
                .claim("userId", USER_ID)
                .claim("email", "probe@nexushub.test")
                .claim("scope", scope)
                .build();
        try {
            JWSObject jws = new JWSObject(new JWSHeader(JWSAlgorithm.HS512), new Payload(claims.toJSONObject()));
            jws.sign(new MACSigner(SIGNER_KEY.getBytes()));
            return jws.serialize();
        } catch (Exception e) {
            throw new IllegalStateException("Không sinh được token test", e);
        }
    }
}
