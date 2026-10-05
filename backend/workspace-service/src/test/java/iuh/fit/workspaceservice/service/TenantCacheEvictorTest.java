package iuh.fit.workspaceservice.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import iuh.fit.workspaceservice.support.RedisTestConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.transaction.TestTransaction;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@Import({TenantCacheEvictor.class, RedisTestConfig.class})
@ActiveProfiles("test")
class TenantCacheEvictorTest {

    private static final String KEY = "tenant:status:tenant-defer-test";

    @Autowired
    private TenantCacheEvictor cacheEvictor;

    private ListAppender<ILoggingEvent> logs;

    @BeforeEach
    void setUp() {
        Logger logger = (Logger) LoggerFactory.getLogger(TenantCacheEvictor.class);
        logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void tearDown() {
        Logger logger = (Logger) LoggerFactory.getLogger(TenantCacheEvictor.class);
        logger.detachAppender(logs);
        if (!TestTransaction.isActive()) {
            TestTransaction.start();
        }
    }

    @Test
    void doesNotTouchRedisBeforeTheTransactionCommits() {
        cacheEvictor.evictAfterCommit(KEY);

        assertThat(evictionAttemptWasLogged()).isFalse();

        TestTransaction.flagForCommit();
        TestTransaction.end();

        assertThat(evictionAttemptWasLogged()).isTrue();

        TestTransaction.start();
    }

    @Test
    void evictsImmediatelyWhenNoTransactionIsActive() {
        TestTransaction.end();

        cacheEvictor.evictAfterCommit(KEY);

        assertThat(evictionAttemptWasLogged()).isTrue();

        TestTransaction.start();
    }

    private boolean evictionAttemptWasLogged() {
        return logs.list.stream()
                .anyMatch(event -> event.getLevel() == Level.WARN && event.getFormattedMessage().contains(KEY));
    }
}
