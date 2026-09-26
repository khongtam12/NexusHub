package iuh.fit.identityservice.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.time.Instant;

@Slf4j
@Service
@RequiredArgsConstructor
public class TokenRevocationService {

    public static final String KEY_PREFIX = "user:revoked-before:";

    // Phải lớn hơn vòng đời access token (15 phút): hết TTL thì mọi token phát trước mốc đã tự hết hạn.
    static final Duration TTL = Duration.ofMinutes(20);

    private final StringRedisTemplate redisTemplate;

    /**
     * Đánh dấu mọi access token của user phát tới thời điểm này là vô hiệu ở gateway. Ghi sau khi
     * giao dịch commit để thao tác bị rollback (ví dụ ghi audit lỗi) không để lại cờ thu hồi.
     * Lỗi Redis không được phá thao tác quản trị đã thành công — rơi về độ trễ tối đa 15 phút.
     */
    public void revokeSessionsIssuedUntilNow(String userId) {
        String value = String.valueOf(Instant.now().getEpochSecond());
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    write(userId, value);
                }
            });
        } else {
            write(userId, value);
        }
    }

    private void write(String userId, String value) {
        try {
            redisTemplate.opsForValue().set(KEY_PREFIX + userId, value, TTL);
        } catch (Exception e) {
            log.warn("Không ghi được cờ thu hồi token cho userId={}: {}", userId, e.getMessage());
        }
    }
}
