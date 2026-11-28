package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.repository.HelpCenterArticleDailyViewsRepository;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

@Slf4j
@Component
public class HelpCenterViewCounter {

    record Key(String tenantId, String contentId, LocalDate date) {
    }

    private final HelpCenterArticleDailyViewsRepository repository;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final Map<Key, LongAdder> pending = new ConcurrentHashMap<>();

    @Autowired
    public HelpCenterViewCounter(HelpCenterArticleDailyViewsRepository repository,
            TransactionTemplate transactionTemplate) {
        this(repository, transactionTemplate, Clock.systemUTC());
    }

    HelpCenterViewCounter(HelpCenterArticleDailyViewsRepository repository,
            TransactionTemplate transactionTemplate, Clock clock) {
        this.repository = repository;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    public void increment(String tenantId, String contentId) {
        Key key = new Key(tenantId, contentId, LocalDate.now(clock));
        pending.computeIfAbsent(key, k -> new LongAdder()).increment();
    }

    @Scheduled(fixedDelayString = "${knowledge.help-center.view-flush-ms:60000}",
            initialDelayString = "${knowledge.help-center.view-flush-ms:60000}")
    public void flush() {
        LocalDate today = LocalDate.now(clock);
        for (Map.Entry<Key, LongAdder> entry : pending.entrySet()) {
            Key key = entry.getKey();
            long delta = entry.getValue().sumThenReset();
            if (delta <= 0) {
                if (key.date().isBefore(today)) {
                    pending.remove(key, entry.getValue());
                }
                continue;
            }
            try {
                transactionTemplate.executeWithoutResult(status ->
                        repository.addViews(key.tenantId(), key.contentId(), key.date(), delta));
            } catch (RuntimeException ex) {
                entry.getValue().add(delta);
                log.warn("Could not flush help center views for content {}: {}", key.contentId(), ex.getMessage());
            }
        }
    }

    @PreDestroy
    void flushOnShutdown() {
        flush();
    }

    int pendingKeys() {
        return pending.size();
    }
}
