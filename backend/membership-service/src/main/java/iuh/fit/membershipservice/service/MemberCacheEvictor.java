package iuh.fit.membershipservice.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class MemberCacheEvictor {

    private final StringRedisTemplate redisTemplate;

    public void evictAfterCommit(String tenantId, String userId) {
        List<String> keys = List.of(
                "perm:" + tenantId + ":" + userId,
                "member-role:" + tenantId + ":" + userId);
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            evict(keys);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                evict(keys);
            }
        });
    }

    private void evict(List<String> keys) {
        try {
            redisTemplate.delete(keys);
        } catch (RuntimeException e) {
            log.warn("Could not evict member caches {}: {}", keys, e.getMessage());
        }
    }
}
