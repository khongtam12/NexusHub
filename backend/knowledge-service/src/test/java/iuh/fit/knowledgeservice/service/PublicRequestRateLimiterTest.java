package iuh.fit.knowledgeservice.service;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PublicRequestRateLimiterTest {

    private static final class MutableClock extends Clock {
        Instant now = Instant.parse("2026-11-18T10:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void feedbackLimitedPerIpWithinWindow_thenResets() {
        MutableClock clock = new MutableClock();
        PublicRequestRateLimiter limiter = new PublicRequestRateLimiter(clock);

        for (int i = 0; i < 20; i++) {
            assertTrue(limiter.tryAcquire(PublicRequestRateLimiter.Action.FEEDBACK, "1.2.3.4"));
        }
        assertFalse(limiter.tryAcquire(PublicRequestRateLimiter.Action.FEEDBACK, "1.2.3.4"));
        // IP khác và loại request khác không bị ảnh hưởng.
        assertTrue(limiter.tryAcquire(PublicRequestRateLimiter.Action.FEEDBACK, "5.6.7.8"));
        assertTrue(limiter.tryAcquire(PublicRequestRateLimiter.Action.VIEW, "1.2.3.4"));

        clock.now = clock.now.plusSeconds(600);
        assertTrue(limiter.tryAcquire(PublicRequestRateLimiter.Action.FEEDBACK, "1.2.3.4"));
    }

    @Test
    void viewLimitIsHigher() {
        PublicRequestRateLimiter limiter = new PublicRequestRateLimiter(new MutableClock());
        for (int i = 0; i < 120; i++) {
            assertTrue(limiter.tryAcquire(PublicRequestRateLimiter.Action.VIEW, "1.2.3.4"));
        }
        assertFalse(limiter.tryAcquire(PublicRequestRateLimiter.Action.VIEW, "1.2.3.4"));
    }
}
