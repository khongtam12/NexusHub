package iuh.fit.apigateway.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;

/**
 * Từ chối JWT còn hạn nhưng phát trước lúc identity-service khoá tài khoản / buộc đăng xuất.
 * Fail-open khi Redis lỗi: sự cố Redis không được biến thành 401 toàn hệ thống; kẻ hưởng lợi
 * chỉ là tài khoản vừa bị khoá và chỉ trong cửa sổ Redis chết (không tệ hơn độ trễ 15 phút cũ).
 */
@Slf4j
public class RevocationAwareJwtDecoder implements ReactiveJwtDecoder {

    static final String KEY_PREFIX = "user:revoked-before:";

    // Redis chết thì Lettuce mặc định chờ lệnh tới 60 giây; không để mỗi request bị treo chừng đó.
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
        String userId = jwt.getClaimAsString("userId");
        if (userId == null) {
            userId = jwt.getSubject();
        }
        Instant issuedAt = jwt.getIssuedAt();
        if (userId == null || issuedAt == null) {
            return Mono.just(jwt);
        }

        String key = KEY_PREFIX + userId;
        return Mono.defer(() -> redisTemplate.opsForValue().get(key))
                .timeout(REDIS_TIMEOUT)
                .onErrorResume(e -> {
                    log.warn("Không đọc được cờ thu hồi token (fail-open) cho key={}: {}", key, e.getMessage());
                    return Mono.empty();
                })
                .filter(revokedBefore -> isRevoked(revokedBefore, issuedAt, key))
                .flatMap(revokedBefore -> Mono.<Jwt>error(new BadJwtException("Token has been revoked")))
                .defaultIfEmpty(jwt);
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
