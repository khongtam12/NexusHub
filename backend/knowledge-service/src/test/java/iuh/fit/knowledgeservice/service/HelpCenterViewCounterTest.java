package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.repository.HelpCenterArticleDailyViewsRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HelpCenterViewCounterTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 18);

    @Mock
    private HelpCenterArticleDailyViewsRepository repository;

    /** TransactionTemplate chạy callback ngay, không cần transaction manager thật. */
    private final TransactionTemplate tx = new TransactionTemplate() {
        @Override
        public <T> T execute(TransactionCallback<T> action) {
            return action.doInTransaction(new SimpleTransactionStatus());
        }
    };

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
    void manyViewsBecomeOneUpsertPerArticleAndDay() {
        HelpCenterViewCounter counter = new HelpCenterViewCounter(repository, tx, new MutableClock());
        for (int i = 0; i < 5; i++) {
            counter.increment("t1", "c1");
        }
        counter.increment("t1", "c2");

        counter.flush();

        verify(repository).addViews("t1", "c1", TODAY, 5L);
        verify(repository).addViews("t1", "c2", TODAY, 1L);
    }

    @Test
    void secondFlushWithoutNewViews_writesNothing() {
        HelpCenterViewCounter counter = new HelpCenterViewCounter(repository, tx, new MutableClock());
        counter.increment("t1", "c1");
        counter.flush();
        counter.flush();

        verify(repository, times(1)).addViews(anyString(), anyString(), any(), anyLong());
    }

    @Test
    void failedWrite_keepsCountForNextFlush() {
        HelpCenterViewCounter counter = new HelpCenterViewCounter(repository, tx, new MutableClock());
        counter.increment("t1", "c1");
        counter.increment("t1", "c1");
        when(repository.addViews("t1", "c1", TODAY, 2L))
                .thenThrow(new IllegalStateException("db down"))
                .thenReturn(1);

        counter.flush();
        counter.flush();

        verify(repository, times(2)).addViews("t1", "c1", TODAY, 2L);
    }

    @Test
    void viewsAcrossMidnight_goToTheirOwnDay_andOldEmptyKeysAreDropped() {
        MutableClock clock = new MutableClock();
        HelpCenterViewCounter counter = new HelpCenterViewCounter(repository, tx, clock);
        counter.increment("t1", "c1");
        clock.now = Instant.parse("2026-11-19T00:00:05Z");
        counter.increment("t1", "c1");

        counter.flush();
        verify(repository).addViews("t1", "c1", TODAY, 1L);
        verify(repository).addViews("t1", "c1", TODAY.plusDays(1), 1L);

        counter.flush();
        assertEquals(1, counter.pendingKeys());
        verify(repository, never()).addViews("t1", "c1", TODAY, 0L);
    }
}
