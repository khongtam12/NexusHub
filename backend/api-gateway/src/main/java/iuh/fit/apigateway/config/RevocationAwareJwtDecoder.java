package iuh.fit.apigateway.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;

public class RevocationAwareJwtDecoder implements ReactiveJwtDecoder {

    private static final Logger log = LoggerFactory.getLogger(RevocationAwareJwtDecoder.class);

    static final String KEY_PREFIX = "user:revoked-before:";

    static final String SESSION_KEY_PREFIX = "session:revoked:";

    static final Duration REDIS_TIMEOUT = Duration.ofMillis(500);

    private final ReactiveJwtDecoder delegate;
    private final ReactiveStringRedisTemplate redisTemplate;

    public RevocationAwareJwtDecoder(ReactiveJwtDecoder delegate, ReactiveStringRedisTemplate redisTemplate) {
        this.delegate = delegate;
        this.redisTemplate = redisTemplate;
    }

    @Override
    public Mono<Jwt> decode(String token) throws JwtException {
        return delegate.decode(token).flatMap(this::rejectIfRevoked);
    }

    private Mono<Jwt> rejectIfRevoked(Jwt jwt) {
        return Mono.zip(userRevoked(jwt), sessionRevoked(jwt))
                .flatMap(revoked -> revoked.getT1() || revoked.getT2()
                        ? Mono.<Jwt>error(new BadJwtException("Token has been revoked"))
                        : Mono.just(jwt));
    }

    private Mono<Boolean> userRevoked(Jwt jwt) {
        String userId = jwt.getClaimAsString("userId");
        if (userId == null) {
            userId = jwt.getSubject();
        }
        Instant issuedAt = jwt.getIssuedAt();
        if (userId == null || issuedAt == null) {
            return Mono.just(false);
        }

        String key = KEY_PREFIX + userId;
        return Mono.defer(() -> redisTemplate.opsForValue().get(key))
                .timeout(REDIS_TIMEOUT)
                .onErrorResume(e -> {
                    log.warn("Không đọc được cờ thu hồi token (fail-open) cho key={}: {}", key, e.getMessage());
                    return Mono.empty();
                })
                .map(revokedBefore -> isRevoked(revokedBefore, issuedAt, key))
                .defaultIfEmpty(false);
    }

    private Mono<Boolean> sessionRevoked(Jwt jwt) {
        String sessionId = jwt.getClaimAsString("sid");
        if (sessionId == null || sessionId.isBlank()) {
            return Mono.just(false);
        }

        String key = SESSION_KEY_PREFIX + sessionId;
        return Mono.defer(() -> redisTemplate.opsForValue().get(key))
                .timeout(REDIS_TIMEOUT)
                .onErrorResume(e -> {
                    log.warn("Không đọc được cờ thu hồi phiên (fail-open) cho key={}: {}", key, e.getMessage());
                    return Mono.empty();
                })
                .map(marker -> true)
                .defaultIfEmpty(false);
    }

    private boolean isRevoked(String revokedBefore, Instant issuedAt, String key) {
        try {
            return issuedAt.getEpochSecond() <= Long.parseLong(revokedBefore.trim());
        } catch (NumberFormatException e) {
            log.warn("Giá trị cờ thu hồi không hợp lệ cho key={}: '{}'", key, revokedBefore);
            return false;
        }
    }
}
