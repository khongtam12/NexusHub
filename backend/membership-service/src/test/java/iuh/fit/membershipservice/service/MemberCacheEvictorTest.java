package iuh.fit.membershipservice.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MemberCacheEvictorTest {

    private StringRedisTemplate redisTemplate;
    private MemberCacheEvictor evictor;

    @BeforeEach
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        evictor = new MemberCacheEvictor(redisTemplate);
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void evictAfterCommitDeletesPermissionAndRoleKeysImmediatelyWithoutActiveTransaction() {
        evictor.evictAfterCommit("tenant-a", "user-1");

        verify(redisTemplate).delete(List.of("perm:tenant-a:user-1", "member-role:tenant-a:user-1"));
    }

    @Test
    void evictAfterCommitDefersRedisDeleteUntilAfterTransactionCommit() {
        TransactionSynchronizationManager.initSynchronization();

        evictor.evictAfterCommit("tenant-a", "user-1");

        verify(redisTemplate, never()).delete(List.of("perm:tenant-a:user-1", "member-role:tenant-a:user-1"));

        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
        }

        verify(redisTemplate).delete(List.of("perm:tenant-a:user-1", "member-role:tenant-a:user-1"));
    }

    @Test
    void evictAfterCommitSwallowsRedisFailureWithoutBreakingRevocationFlow() {
        List<String> expectedKeys = List.of("perm:tenant-a:user-1", "member-role:tenant-a:user-1");
        when(redisTemplate.delete(expectedKeys)).thenThrow(new RuntimeException("Redis connection refused"));

        assertThatCode(() -> evictor.evictAfterCommit("tenant-a", "user-1"))
                .doesNotThrowAnyException();

        verify(redisTemplate).delete(expectedKeys);
    }
}

