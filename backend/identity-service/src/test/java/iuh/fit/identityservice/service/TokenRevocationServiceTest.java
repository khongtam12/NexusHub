package iuh.fit.identityservice.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;

class TokenRevocationServiceTest {

    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOps;
    private TokenRevocationService service;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        service = new TokenRevocationService(redisTemplate);
    }

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void writesRevocationMarkerWithCurrentEpochSecondAndTtl() {
        long before = Instant.now().getEpochSecond();

        service.revokeSessionsIssuedUntilNow("user-1");

        org.mockito.ArgumentCaptor<String> value = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(valueOps).set(eq("user:revoked-before:user-1"), value.capture(), eq(TokenRevocationService.TTL));
        assertThat(Long.parseLong(value.getValue()))
                .isBetween(before, Instant.now().getEpochSecond());
    }

    @Test
    void ttlOutlivesTheFifteenMinuteAccessToken() {
        assertThat(TokenRevocationService.TTL.toMinutes()).isGreaterThan(15);
    }

    @Test
    void redisFailureNeverPropagatesToTheAdminOperation() {
        doThrow(new RuntimeException("Redis down")).when(valueOps).set(anyString(), anyString(), any(java.time.Duration.class));

        assertThatCode(() -> service.revokeSessionsIssuedUntilNow("user-1")).doesNotThrowAnyException();
    }

    @Test
    void insideATransactionTheWriteWaitsForCommit() {
        TransactionSynchronizationManager.initSynchronization();

        service.revokeSessionsIssuedUntilNow("user-1");

        verify(valueOps, never()).set(anyString(), anyString(), any(java.time.Duration.class));

        List<TransactionSynchronization> synchronizations =
                TransactionSynchronizationManager.getSynchronizations();
        synchronizations.forEach(TransactionSynchronization::afterCommit);

        verify(valueOps).set(eq("user:revoked-before:user-1"), anyString(), eq(TokenRevocationService.TTL));
    }

    @Test
    void aRolledBackTransactionLeavesNoMarker() {
        TransactionSynchronizationManager.initSynchronization();

        service.revokeSessionsIssuedUntilNow("user-1");
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        verify(valueOps, never()).set(anyString(), anyString(), any(java.time.Duration.class));
    }
}
