package iuh.fit.apigateway.config;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSObject;
import com.nimbusds.jose.Payload;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;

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
class ForwardedIdentityHeadersTest {

    private static final String SIGNER_KEY =
            "test-signer-key-must-be-at-least-64-bytes-long-for-hs512-algorithm-padding";
    private static final String USER_ID = "header-user-id";
    private static final String SESSION_ID = "header-session-id";

    private static final java.util.concurrent.atomic.AtomicInteger HITS = new java.util.concurrent.atomic.AtomicInteger();

    private static final DisposableServer ECHO = HttpServer.create()
            .port(0)
            .route(routes -> routes
                    .get("/api/v1/auth/echo", (request, response) -> {
                        HITS.incrementAndGet();
                        return response.sendString(Mono.just(identity(request)));
                    })
                    .get("/ws", (request, response) -> response.sendString(Mono.just(identity(request)))))
            .bindNow();

    private static String identity(reactor.netty.http.server.HttpServerRequest request) {
        return "user=" + request.requestHeaders().get("X-User-Id")
                + ";session=" + request.requestHeaders().get("X-Session-Id");
    }

    @DynamicPropertySource
    static void routeToEcho(DynamicPropertyRegistry registry) {
        registry.add("identity.service.base-url", () -> "http://localhost:" + ECHO.port());
        registry.add("ws.message.service.base-url", () -> "http://localhost:" + ECHO.port());
    }

    @AfterAll
    static void stopEcho() {
        ECHO.disposeNow();
    }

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
    void forwardsEachRequestExactlyOnce() {
        int before = HITS.get();
        echo("/api/v1/auth/echo", token(SESSION_ID), null);
        assertThat(HITS.get() - before).isEqualTo(1);
    }

    @Test
    void forwardsTheCallersUserAndSessionFromTheToken() {
        assertThat(echo("/api/v1/auth/echo", token(SESSION_ID), null))
                .isEqualTo("user=" + USER_ID + ";session=" + SESSION_ID);
    }

    @Test
    void forwardsTheSessionOnTheWebsocketRoute() {
        assertThat(echo("/ws", token(SESSION_ID), null))
                .isEqualTo("user=" + USER_ID + ";session=" + SESSION_ID);
    }

    @Test
    void replacesIdentityHeadersSentByTheClient() {
        assertThat(echo("/api/v1/auth/echo", token(SESSION_ID), "spoofed"))
                .isEqualTo("user=" + USER_ID + ";session=" + SESSION_ID);
    }

    @Test
    void dropsTheSessionHeaderForATokenWithoutSession() {
        assertThat(echo("/api/v1/auth/echo", token(null), "spoofed"))
                .isEqualTo("user=" + USER_ID + ";session=null");
    }

    private String echo(String path, String token, String spoofed) {
        WebTestClient.RequestHeadersSpec<?> spec = webTestClient.get()
                .uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        if (spoofed != null) {
            spec = spec.header("X-User-Id", spoofed).header("X-Session-Id", spoofed);
        }
        return spec.exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();
    }

    private String token(String sessionId) {
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .subject(USER_ID)
                .issuer("nexushub")
                .issueTime(new Date())
                .expirationTime(Date.from(Instant.now().plus(15, ChronoUnit.MINUTES)))
                .jwtID(UUID.randomUUID().toString())
                .claim("userId", USER_ID)
                .claim("email", "caller@nexushub.test")
                .claim("scope", "USER");
        if (sessionId != null) {
            claims.claim("sid", sessionId);
        }
        try {
            JWSObject jwsObject = new JWSObject(
                    new JWSHeader(JWSAlgorithm.HS512), new Payload(claims.build().toJSONObject()));
            jwsObject.sign(new MACSigner(SIGNER_KEY.getBytes()));
            return jwsObject.serialize();
        } catch (Exception e) {
            throw new IllegalStateException("Không sinh được token test", e);
        }
    }
}
