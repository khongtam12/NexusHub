package iuh.fit.channelservice.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

@Service
public class WidgetWriteRateLimiter {
    public enum Operation {
        MESSAGE, ATTACHMENT
    }

    private static final DefaultRedisScript<Long> TAKE = new DefaultRedisScript<>("""
            local key = KEYS[1]
            local ttl = redis.call('PTTL', key)
            if ttl < 0 then
                redis.call('SET', key, 1, 'EX', ARGV[2])
                return 0
            end
            if tonumber(redis.call('GET', key) or '0') >= tonumber(ARGV[1]) then
                return math.max(1, math.ceil(ttl / 1000))
            end
            redis.call('INCR', key)
            return 0
            """, Long.class);

    private final StringRedisTemplate redis;
    private final boolean enabled;
    private final Budget messages;
    private final Budget attachments;

    public WidgetWriteRateLimiter(StringRedisTemplate redis,
            @Value("${WIDGET_WRITE_RATE_LIMIT_ENABLED:false}") boolean enabled,
            @Value("${WIDGET_WRITE_RATE_LIMIT_MESSAGES:12}") int messageCount,
            @Value("${WIDGET_WRITE_RATE_LIMIT_MESSAGE_WINDOW_SECONDS:30}") int messageWindow,
            @Value("${WIDGET_WRITE_RATE_LIMIT_ATTACHMENTS:12}") int attachmentCount,
            @Value("${WIDGET_WRITE_RATE_LIMIT_ATTACHMENT_WINDOW_SECONDS:60}") int attachmentWindow) {
        this.redis = redis;
        this.enabled = enabled;
        this.messages = new Budget(messageCount, messageWindow);
        this.attachments = new Budget(attachmentCount, attachmentWindow);
    }

    public long retryAfterSeconds(Operation operation, String channelId, String verifiedGuestId) {
        if (!enabled)
            return 0;
        Budget budget = operation == Operation.MESSAGE ? messages : attachments;

        String key = "widget:write-limit:v1:" + operation.name() + ":" + digest(channelId, verifiedGuestId);
        Long result = redis.execute(TAKE, List.of(key), Integer.toString(budget.count()),
                Integer.toString(budget.seconds()));
        if (result == null || result < 0)
            throw new IllegalStateException("Widget rate limit decision unavailable");
        return result;
    }

    private static String digest(String channelId, String guestId) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest((channelId + "\n" + guestId).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private record Budget(int count, int seconds) {
        private Budget {
            if (count < 1 || seconds < 1)
                throw new IllegalArgumentException("Widget rate limits must be positive");
        }
    }
}
