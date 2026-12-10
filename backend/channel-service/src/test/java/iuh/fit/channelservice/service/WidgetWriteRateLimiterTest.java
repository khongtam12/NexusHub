package iuh.fit.channelservice.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;

import static iuh.fit.channelservice.service.WidgetWriteRateLimiter.Operation.ATTACHMENT;
import static iuh.fit.channelservice.service.WidgetWriteRateLimiter.Operation.MESSAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WidgetWriteRateLimiterTest {
    @Mock
    private StringRedisTemplate redis;

    @Test
    void disabledDoesNotUseRedis() {
        assertThat(limiter(false).retryAfterSeconds(MESSAGE, "channel", "guest")).isZero();
        verifyNoInteractions(redis);
    }

    @Test
    void usesIndependentBudgetsAndStableKeysPerChannelAndGuest() {
        var messageKeys = new java.util.ArrayList<List<String>>();
        var uploadKeys = new java.util.ArrayList<List<String>>();
        when(redis.execute(any(), anyList(), eq("12"), eq("30"))).thenAnswer(invocation -> {
            messageKeys.add(invocation.getArgument(1));
            return 0L;
        });
        when(redis.execute(any(), anyList(), eq("12"), eq("60"))).thenAnswer(invocation -> {
            uploadKeys.add(invocation.getArgument(1));
            return 9L;
        });
        var limiter = limiter(true);

        assertThat(limiter.retryAfterSeconds(MESSAGE, "channel-1", "guest-1")).isZero();
        assertThat(limiter.retryAfterSeconds(MESSAGE, "channel-1", "guest-1")).isZero();
        limiter.retryAfterSeconds(MESSAGE, "channel-2", "guest-1");
        limiter.retryAfterSeconds(MESSAGE, "channel-1", "guest-2");
        assertThat(limiter.retryAfterSeconds(ATTACHMENT, "channel-1", "guest-1")).isEqualTo(9);

        assertThat(messageKeys.get(0)).isEqualTo(messageKeys.get(1));
        assertThat(List.of(messageKeys.get(0), messageKeys.get(2), messageKeys.get(3), uploadKeys.get(0)))
                .doesNotHaveDuplicates();
        assertThat(messageKeys.get(0).get(0)).doesNotContain("guest-1");
    }

    @Test
    void missingDecisionIsNotTreatedAsAllowed() {
        assertThatThrownBy(() -> limiter(true).retryAfterSeconds(MESSAGE, "channel", "guest"))
                .isInstanceOf(IllegalStateException.class);
    }

    private WidgetWriteRateLimiter limiter(boolean enabled) {
        return new WidgetWriteRateLimiter(redis, enabled, 12, 30, 12, 60);
    }
}
