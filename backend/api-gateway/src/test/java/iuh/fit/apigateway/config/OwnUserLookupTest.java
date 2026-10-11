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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class OwnUserLookupTest {

    private static final String SIGNER_KEY =
            "test-signer-key-must-be-at-least-64-bytes-long-for-hs512-algorithm-padding";

    private static final String CALLER_ID = "caller-user-id";
    private static final String OTHER_USER_ID = "someone-else-user-id";

    @Autowired
    private WebTestClient webTestClient;

    @MockBean
    private ReactiveStringRedisTemplate redisTemplate;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        ReactiveValueOperations<String, String> valueOps = mock(ReactiveValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(any())).thenReturn(Mono.empty());
        when(valueOps.set(any(), any(), any(Duration.class))).thenReturn(Mono.just(true));
    }

    @Test
    void callerCanListTheirOwnWorkspaces() {
        assertThat(statusOf("/api/v1/tenant/user/" + CALLER_ID, token()))
                .isNotEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void callerCanListTheirOwnMemberships() {
        assertThat(statusOf("/api/v1/member/user/" + CALLER_ID, token()))
                .isNotEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void listingAnotherUsersWorkspacesIsBlocked() {
        assertThat(statusOf("/api/v1/tenant/user/" + OTHER_USER_ID, token()))
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void listingAnotherUsersMembershipsIsBlocked() {
        assertThat(statusOf("/api/v1/member/user/" + OTHER_USER_ID, token()))
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void anonymousRequestStillRequiresAuthentication() {
        assertThat(statusOf("/api/v1/member/user/" + OTHER_USER_ID, null))
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private HttpStatus statusOf(String path, String token) {
        WebTestClient.RequestHeadersSpec<?> spec = webTestClient.get().uri(path);
        if (token != null) {
            spec = spec.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return HttpStatus.valueOf(spec.exchange()
                .returnResult(Void.class)
                .getStatus()
                .value());
    }

    private String token() {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(CALLER_ID)
                .issuer("nexushub")
                .issueTime(new Date())
                .expirationTime(Date.from(Instant.now().plus(15, ChronoUnit.MINUTES)))
                .jwtID(UUID.randomUUID().toString())
                .claim("userId", CALLER_ID)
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
