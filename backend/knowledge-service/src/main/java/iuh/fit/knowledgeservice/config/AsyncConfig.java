package iuh.fit.knowledgeservice.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * Giai đoạn D6 (knowledge-w1-master-execution-plan-v1.0.md, §4.5 v0.1) --
 * executor RIÊNG cho crawl, cố ý không dùng executor mặc định của Spring
 * (unbounded): một cú crawl 200 trang chạy hàng phút có thể chiếm hết luồng
 * của request thường, làm cả service không phản hồi.
 *
 * <p>{@code corePoolSize=2} + {@code queueCapacity=20} đúng con số đã chốt ở
 * §4.5. Vượt hàng đợi -> {@link ThreadPoolExecutor.AbortPolicy} (mặc định)
 * ném {@code TaskRejectedException} thay vì âm thầm chạy trên luồng gọi
 * (CallerRunsPolicy) -- chạy trên luồng gọi ở đây nghĩa là chiếm luôn luồng
 * HTTP, đúng thứ tách executor để tránh.
 */
@Configuration
@EnableAsync
public class AsyncConfig {

    public static final String SOURCE_SYNC_EXECUTOR = "sourceSyncExecutor";

    @Bean(SOURCE_SYNC_EXECUTOR)
    public TaskExecutor sourceSyncExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(20);
        executor.setThreadNamePrefix("source-sync-");
        // Crawl có thể đang chạy dở khi shutdown -- chờ tối đa 30s để run
        // hiện tại kịp ghi trạng thái cuối vào DB thay vì bỏ lửng ở RUNNING.
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.initialize();
        return executor;
    }
}
