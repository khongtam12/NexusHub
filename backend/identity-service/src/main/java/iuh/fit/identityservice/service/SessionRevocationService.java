package iuh.fit.identityservice.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.util.Collection;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class SessionRevocationService {

    public static final String KEY_PREFIX = "session:revoked:";
    public static final String CHANNEL = "session.revoked";

    static final Duration TTL = Duration.ofMinutes(20);

    private final StringRedisTemplate redisTemplate;

    public void revoke(String sessionId) {
        revokeAll(List.of(sessionId));
    }

    public void revokeAll(Collection<String> sessionIds) {
        List<String> ids = sessionIds.stream().filter(id -> id != null && !id.isBlank()).distinct().toList();
        if (ids.isEmpty()) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    ids.forEach(SessionRevocationService.this::write);
                }
            });
        } else {
            ids.forEach(this::write);
        }
    }

    private void write(String sessionId) {
        try {
            redisTemplate.opsForValue().set(KEY_PREFIX + sessionId, "1", TTL);
            redisTemplate.convertAndSend(CHANNEL, sessionId);
        } catch (Exception e) {
            log.warn("Không ghi được cờ thu hồi phiên sessionId={}: {}", sessionId, e.getMessage());
        }
    }
}
