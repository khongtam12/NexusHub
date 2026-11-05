package iuh.fit.identityservice.service;

import iuh.fit.identityservice.util.EmailNormalizer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Slf4j
@Service
public class AuthAttemptLimiter {

    static final Duration WINDOW = Duration.ofMinutes(15);

    private static final String LOGIN_ACCOUNT_PREFIX = "auth:login:account:";
    private static final String LOGIN_IP_PREFIX = "auth:login:ip:";
    private static final String OTP_ACCOUNT_PREFIX = "auth:otp:account:";
    private static final int MAX_KEY_VALUE_LENGTH = 320;

    private final StringRedisTemplate redisTemplate;
    private final int maxLoginFailuresPerAccount;
    private final int maxLoginFailuresPerIp;
    private final int maxOtpFailuresPerAccount;

    public AuthAttemptLimiter(
            StringRedisTemplate redisTemplate,
            @Value("${auth.attempts.login-per-account:10}") int maxLoginFailuresPerAccount,
            @Value("${auth.attempts.login-per-ip:100}") int maxLoginFailuresPerIp,
            @Value("${auth.attempts.otp-per-account:10}") int maxOtpFailuresPerAccount) {
        this.redisTemplate = redisTemplate;
        this.maxLoginFailuresPerAccount = maxLoginFailuresPerAccount;
        this.maxLoginFailuresPerIp = maxLoginFailuresPerIp;
        this.maxOtpFailuresPerAccount = maxOtpFailuresPerAccount;
    }

    public boolean isLoginBlocked(String email, String ipAddress) {
        return reachedLimit(accountKey(LOGIN_ACCOUNT_PREFIX, email), maxLoginFailuresPerAccount)
                || reachedLimit(ipKey(ipAddress), maxLoginFailuresPerIp);
    }

    public void recordLoginFailure(String email, String ipAddress) {
        increment(accountKey(LOGIN_ACCOUNT_PREFIX, email));
        increment(ipKey(ipAddress));
    }

    public void clearLoginFailures(String email) {
        delete(accountKey(LOGIN_ACCOUNT_PREFIX, email));
    }

    public boolean isOtpBlocked(String email) {
        return reachedLimit(accountKey(OTP_ACCOUNT_PREFIX, email), maxOtpFailuresPerAccount);
    }

    public void recordOtpFailure(String email) {
        increment(accountKey(OTP_ACCOUNT_PREFIX, email));
    }

    public void clearOtpFailures(String email) {
        delete(accountKey(OTP_ACCOUNT_PREFIX, email));
    }

    private String accountKey(String prefix, String email) {
        String normalized = EmailNormalizer.normalize(email);
        if (normalized == null || normalized.isEmpty()) {
            return null;
        }
        return prefix + truncate(normalized);
    }

    private String ipKey(String ipAddress) {
        return ipAddress == null || ipAddress.isBlank() ? null : LOGIN_IP_PREFIX + truncate(ipAddress);
    }

    private String truncate(String value) {
        return value.length() > MAX_KEY_VALUE_LENGTH ? value.substring(0, MAX_KEY_VALUE_LENGTH) : value;
    }

    private boolean reachedLimit(String key, int limit) {
        if (key == null) {
            return false;
        }
        try {
            String value = redisTemplate.opsForValue().get(key);
            return value != null && Long.parseLong(value) >= limit;
        } catch (RuntimeException e) {
            log.warn("Could not read attempt counter {}: {}", key, e.getMessage());
            return false;
        }
    }

    private void increment(String key) {
        if (key == null) {
            return;
        }
        try {
            Long count = redisTemplate.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redisTemplate.expire(key, WINDOW);
            }
        } catch (RuntimeException e) {
            log.warn("Could not update attempt counter {}: {}", key, e.getMessage());
        }
    }

    private void delete(String key) {
        if (key == null) {
            return;
        }
        try {
            redisTemplate.delete(key);
        } catch (RuntimeException e) {
            log.warn("Could not clear attempt counter {}: {}", key, e.getMessage());
        }
    }
}
