package iuh.fit.knowledgeservice.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Giới hạn số request theo IP cho các API công khai ghi dữ liệu của Help Center
 * (lượt xem, 👍/👎). Cửa sổ cố định, đếm trong bộ nhớ của từng instance — đủ để
 * chặn spam đơn giản; knowledge-service không dùng Redis.
 */
@Component
public class PublicRequestRateLimiter {

    public enum Action {
        VIEW(120, Duration.ofMinutes(1)),
        FEEDBACK(20, Duration.ofMinutes(10));

        final int maxRequests;
        final Duration window;

        Action(int maxRequests, Duration window) {
            this.maxRequests = maxRequests;
            this.window = window;
        }
    }

    private final Clock clock;
    private final Cache<String, AtomicInteger> counters = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(11))
            .maximumSize(100_000)
            .build();

    public PublicRequestRateLimiter() {
        this(Clock.systemUTC());
    }

    PublicRequestRateLimiter(Clock clock) {
        this.clock = clock;
    }

    /** true nếu request được phép; false khi IP đã vượt hạn mức trong cửa sổ hiện tại. */
    public boolean tryAcquire(Action action, String clientIp) {
        if (clientIp == null || clientIp.isBlank()) {
            clientIp = "unknown";
        }
        long window = clock.millis() / action.window.toMillis();
        String key = action.name() + ":" + clientIp + ":" + window;
        int count = counters.get(key, k -> new AtomicInteger()).incrementAndGet();
        return count <= action.maxRequests;
    }
}
