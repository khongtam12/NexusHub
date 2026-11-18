package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.repository.HelpCenterArticleDailyViewsRepository;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * Đếm lượt xem bài Help Center trong bộ nhớ rồi ghi dồn xuống
 * help_center_article_daily_views theo chu kỳ, để mỗi lượt xem không phải ghi DB.
 * Mất tối đa một chu kỳ dữ liệu nếu instance chết đột ngột — chấp nhận được cho số liệu tham khảo.
 */
@Slf4j
@Component
public class HelpCenterViewCounter {

    record Key(String tenantId, String contentId, LocalDate date) {
    }

    private final HelpCenterArticleDailyViewsRepository repository;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final Map<Key, LongAdder> pending = new ConcurrentHashMap<>();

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
            // Giữ adder trong map (chỉ reset) để lượt xem đến giữa chừng không rơi vào adder đã bị gỡ.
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
                // Trả số đếm lại để lần sau ghi tiếp, không làm mất lượt xem vì DB tạm lỗi.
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
