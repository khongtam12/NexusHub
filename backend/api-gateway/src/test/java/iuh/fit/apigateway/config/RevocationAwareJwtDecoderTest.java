package iuh.fit.apigateway.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Instant;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RevocationAwareJwtDecoderTest {

    private static final String USER_ID = "user-1";
    private static final String KEY = "user:revoked-before:" + USER_ID;

    private ReactiveJwtDecoder delegate;
    private ReactiveStringRedisTemplate redisTemplate;
    private ReactiveValueOperations<String, String> valueOps;
    private RevocationAwareJwtDecoder decoder;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        delegate = mock(ReactiveJwtDecoder.class);
        redisTemplate = mock(ReactiveStringRedisTemplate.class);
        valueOps = mock(ReactiveValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        decoder = new RevocationAwareJwtDecoder(delegate, redisTemplate);
    }

    @Test
    void passesATokenWhenNoMarkerExists() {
        Jwt jwt = jwtIssuedAt(Instant.now());
        when(delegate.decode("t")).thenReturn(Mono.just(jwt));
        when(valueOps.get(KEY)).thenReturn(Mono.empty());

        StepVerifier.create(decoder.decode("t")).expectNext(jwt).verifyComplete();
    }

    @Test
    void rejectsATokenIssuedBeforeTheMarker() {
        long now = Instant.now().getEpochSecond();
        when(delegate.decode("t")).thenReturn(Mono.just(jwtIssuedAt(Instant.ofEpochSecond(now - 60))));
        when(valueOps.get(KEY)).thenReturn(Mono.just(String.valueOf(now)));

        StepVerifier.create(decoder.decode("t")).expectError(BadJwtException.class).verify();
    }

    @Test
    void rejectsATokenIssuedInTheSameSecondAsTheMarker() {
        long now = Instant.now().getEpochSecond();
        when(delegate.decode("t")).thenReturn(Mono.just(jwtIssuedAt(Instant.ofEpochSecond(now))));
        when(valueOps.get(KEY)).thenReturn(Mono.just(String.valueOf(now)));

        StepVerifier.create(decoder.decode("t")).expectError(BadJwtException.class).verify();
    }

    @Test
    void passesATokenIssuedAfterTheMarker() {
        long now = Instant.now().getEpochSecond();
        Jwt jwt = jwtIssuedAt(Instant.ofEpochSecond(now + 5));
        when(delegate.decode("t")).thenReturn(Mono.just(jwt));
        when(valueOps.get(KEY)).thenReturn(Mono.just(String.valueOf(now)));

        StepVerifier.create(decoder.decode("t")).expectNext(jwt).verifyComplete();
    }

    @Test
    void failsOpenWhenRedisErrors() {
        Jwt jwt = jwtIssuedAt(Instant.now());
        when(delegate.decode("t")).thenReturn(Mono.just(jwt));
        when(valueOps.get(KEY)).thenReturn(Mono.error(new IllegalStateException("Redis down")));

        StepVerifier.create(decoder.decode("t")).expectNext(jwt).verifyComplete();
    }

    @Test
    void failsOpenWhenRedisTemplateReturnsNothingUsable() {
        Jwt jwt = jwtIssuedAt(Instant.now());
        when(delegate.decode("t")).thenReturn(Mono.just(jwt));
        when(redisTemplate.opsForValue()).thenReturn(null);

        StepVerifier.create(decoder.decode("t")).expectNext(jwt).verifyComplete();
    }

    @Test
    void failsOpenQuicklyWhenRedisNeverAnswers() {
        Jwt jwt = jwtIssuedAt(Instant.now());
        when(delegate.decode("t")).thenReturn(Mono.just(jwt));
        when(valueOps.get(KEY)).thenReturn(Mono.never());

        StepVerifier.create(decoder.decode("t"))
                .expectNext(jwt)
                .expectComplete()
                .verify(java.time.Duration.ofSeconds(3));
    }

    @Test
    void ignoresAMalformedMarkerValue() {
        Jwt jwt = jwtIssuedAt(Instant.now());
        when(delegate.decode("t")).thenReturn(Mono.just(jwt));
        when(valueOps.get(KEY)).thenReturn(Mono.just("not-a-number"));

        StepVerifier.create(decoder.decode("t")).expectNext(jwt).verifyComplete();
    }

    @Test
    void propagatesSignatureFailuresFromTheDelegate() {
        when(delegate.decode("bad")).thenReturn(Mono.error(new BadJwtException("bad signature")));

        StepVerifier.create(decoder.decode("bad")).expectError(BadJwtException.class).verify();
    }

    @Test
    void rejectsATokenOfARevokedSession() {
        when(delegate.decode("t")).thenReturn(Mono.just(jwtWithSession("session-1")));
        when(valueOps.get(KEY)).thenReturn(Mono.empty());
        when(valueOps.get("session:revoked:session-1")).thenReturn(Mono.just("1"));

        StepVerifier.create(decoder.decode("t")).expectError(BadJwtException.class).verify();
    }

    @Test
    void passesATokenOfAnotherSessionOfTheSameUser() {
        Jwt jwt = jwtWithSession("session-2");
        when(delegate.decode("t")).thenReturn(Mono.just(jwt));
        when(valueOps.get(KEY)).thenReturn(Mono.empty());
        when(valueOps.get("session:revoked:session-1")).thenReturn(Mono.just("1"));
        when(valueOps.get("session:revoked:session-2")).thenReturn(Mono.empty());

        StepVerifier.create(decoder.decode("t")).expectNext(jwt).verifyComplete();
    }

    @Test
    void stillRejectsAUserWideRevocationWhenTheSessionIsFine() {
        long now = Instant.now().getEpochSecond();
        Jwt jwt = Jwt.withTokenValue("t")
                .header("alg", "HS512")
                .subject(USER_ID)
                .claim("userId", USER_ID)
                .claim("sid", "session-1")
                .issuedAt(Instant.ofEpochSecond(now - 60))
                .expiresAt(Instant.ofEpochSecond(now + 840))
                .build();
        when(delegate.decode("t")).thenReturn(Mono.just(jwt));
        when(valueOps.get(KEY)).thenReturn(Mono.just(String.valueOf(now)));
        when(valueOps.get("session:revoked:session-1")).thenReturn(Mono.empty());

        StepVerifier.create(decoder.decode("t")).expectError(BadJwtException.class).verify();
    }

    @Test
    void failsOpenWhenTheSessionLookupErrors() {
        Jwt jwt = jwtWithSession("session-1");
        when(delegate.decode("t")).thenReturn(Mono.just(jwt));
        when(valueOps.get(KEY)).thenReturn(Mono.empty());
        when(valueOps.get("session:revoked:session-1")).thenReturn(Mono.error(new IllegalStateException("Redis down")));

        StepVerifier.create(decoder.decode("t")).expectNext(jwt).verifyComplete();
    }

    private Jwt jwtWithSession(String sessionId) {
        Instant issuedAt = Instant.now();
        return Jwt.withTokenValue("t")
                .header("alg", "HS512")
                .subject(USER_ID)
                .claim("userId", USER_ID)
                .claim("sid", sessionId)
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plusSeconds(900))
                .build();
    }

    private Jwt jwtIssuedAt(Instant issuedAt) {
        return Jwt.withTokenValue("t")
                .header("alg", "HS512")
                .subject(USER_ID)
                .claim("userId", USER_ID)
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plusSeconds(900))
                .build();
    }
}
