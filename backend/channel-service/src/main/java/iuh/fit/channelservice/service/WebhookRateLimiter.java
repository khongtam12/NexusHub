package iuh.fit.channelservice.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;

@Service
@RequiredArgsConstructor
@Slf4j
public class WebhookRateLimiter {
    private static final String KEY_PREFIX = "webhook:rate:";
    private final StringRedisTemplate redisTemplate;

    @Value("${telegram.webhook.rate-limit.max-requests:120}") private int telegramMaxRequests;
    @Value("${telegram.webhook.rate-limit.window-seconds:10}") private int telegramWindowSeconds;
    @Value("${facebook.webhook.rate-limit.max-requests:240}") private int facebookMaxRequests;
    @Value("${facebook.webhook.rate-limit.window-seconds:10}") private int facebookWindowSeconds;

    /** Existing Telegram callers retain their provider-specific bucket. */
    public boolean tryAcquire(String channelId) {
        return tryAcquire("telegram", channelId);
    }

    public boolean tryAcquire(String provider, String subjectId) {
        if (provider == null || provider.isBlank() || subjectId == null || subjectId.isBlank()) return true;
        int maxRequests = ("facebook".equals(provider) || "instagram".equals(provider)) ? facebookMaxRequests : telegramMaxRequests;
        int windowSeconds = ("facebook".equals(provider) || "instagram".equals(provider)) ? facebookWindowSeconds : telegramWindowSeconds;
        long window = Instant.now().getEpochSecond() / windowSeconds;
        String key = KEY_PREFIX + provider + ":" + subjectId + ":" + window;
        try {
            Long count = redisTemplate.opsForValue().increment(key);
            if (count != null && count == 1L) redisTemplate.expire(key, Duration.ofSeconds(windowSeconds + 1L));
            boolean allowed = count == null || count <= maxRequests;
            if (!allowed) log.warn("Webhook rate limit exceeded provider={} subjectId={} count={} windowSeconds={}",
                    provider, subjectId, count, windowSeconds);
            return allowed;
        } catch (Exception ex) {
            log.warn("Could not enforce webhook rate limit; allowing request: {}", ex.getMessage());
            return true;
        }
    }
}
