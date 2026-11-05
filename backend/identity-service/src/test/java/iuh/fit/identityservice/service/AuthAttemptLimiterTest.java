package iuh.fit.identityservice.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AuthAttemptLimiterTest {

    private static final String ACCOUNT_KEY = "auth:login:account:user@example.test";
    private static final String IP_KEY = "auth:login:ip:10.0.0.1";
    private static final String OTP_KEY = "auth:otp:account:user@example.test";

    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;

    private AuthAttemptLimiter limiter;

    @BeforeEach
    void setUp() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        limiter = new AuthAttemptLimiter(redisTemplate, 10, 100, 10);
    }

    @Test
    void allowsLoginBelowTheLimits() {
        when(valueOperations.get(ACCOUNT_KEY)).thenReturn("9");
        when(valueOperations.get(IP_KEY)).thenReturn("99");

        assertThat(limiter.isLoginBlocked("user@example.test", "10.0.0.1")).isFalse();
    }

    @Test
    void blocksAccountAtTheLimitRegardlessOfEmailCase() {
        when(valueOperations.get(ACCOUNT_KEY)).thenReturn("10");

        assertThat(limiter.isLoginBlocked("  USER@Example.test ", "10.0.0.1")).isTrue();
    }

    @Test
    void blocksIpAtTheLimit() {
        when(valueOperations.get(IP_KEY)).thenReturn("100");

        assertThat(limiter.isLoginBlocked("other@example.test", "10.0.0.1")).isTrue();
    }

    @Test
    void firstFailureStartsTheWindowOnlyOnce() {
        when(valueOperations.increment(ACCOUNT_KEY)).thenReturn(1L);
        when(valueOperations.increment(IP_KEY)).thenReturn(5L);

        limiter.recordLoginFailure("user@example.test", "10.0.0.1");

        verify(redisTemplate).expire(ACCOUNT_KEY, AuthAttemptLimiter.WINDOW);
        verify(redisTemplate, never()).expire(IP_KEY, AuthAttemptLimiter.WINDOW);
    }

    @Test
    void clearingKeepsTheIpCounter() {
        limiter.clearLoginFailures("user@example.test");

        verify(redisTemplate).delete(ACCOUNT_KEY);
        verify(redisTemplate, never()).delete(IP_KEY);
    }

    @Test
    void missingIdentifiersAreIgnored() {
        limiter.recordLoginFailure(null, null);

        assertThat(limiter.isLoginBlocked(null, " ")).isFalse();
        verify(valueOperations, never()).increment(anyString());
    }

    @Test
    void otpUsesItsOwnCounter() {
        when(valueOperations.get(OTP_KEY)).thenReturn("10");

        assertThat(limiter.isOtpBlocked("user@example.test")).isTrue();
        assertThat(limiter.isLoginBlocked("user@example.test", null)).isFalse();
    }

    @Test
    void redisFailureDoesNotBlockLogin() {
        when(valueOperations.get(anyString())).thenThrow(new RedisConnectionFailureException("down"));
        when(valueOperations.increment(anyString())).thenThrow(new RedisConnectionFailureException("down"));

        limiter.recordLoginFailure("user@example.test", "10.0.0.1");

        assertThat(limiter.isLoginBlocked("user@example.test", "10.0.0.1")).isFalse();
        assertThat(limiter.isOtpBlocked("user@example.test")).isFalse();
    }
}
