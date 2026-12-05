package iuh.fit.knowledgeservice.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class PublicRequestRateLimiter {

    public enum Action {
        VIEW(120, Duration.ofMinutes(1)),
        ARTICLE_IMAGES(120, Duration.ofMinutes(1)),
        ARTICLE_FILES(60, Duration.ofMinutes(1)),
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
