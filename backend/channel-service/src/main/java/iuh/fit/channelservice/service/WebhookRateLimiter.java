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

    private static final String KEY_PREFIX = "telegram:webhook:rate:";

    private final StringRedisTemplate redisTemplate;

    @Value("${telegram.webhook.rate-limit.max-requests:120}")
    private int maxRequests;

    @Value("${telegram.webhook.rate-limit.window-seconds:10}")
    private int windowSeconds;

    public boolean tryAcquire(String channelId) {
        if (channelId == null || channelId.isBlank()) {
            return true;
        }
        long window = Instant.now().getEpochSecond() / windowSeconds;
        String key = KEY_PREFIX + channelId + ":" + window;
        try {
            Long count = redisTemplate.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redisTemplate.expire(key, Duration.ofSeconds(windowSeconds + 1L));
            }
            boolean allowed = count == null || count <= maxRequests;
            if (!allowed) {
                log.warn("Vượt giới hạn gọi webhook Telegram cho channelId={} ({} lần trong {} giây)",
                        channelId, count, windowSeconds);
            }
            return allowed;
        } catch (Exception ex) {
            log.warn("Không kiểm tra được giới hạn gọi webhook (Redis lỗi), tạm cho qua: {}", ex.getMessage());
            return true;
        }
    }
}
