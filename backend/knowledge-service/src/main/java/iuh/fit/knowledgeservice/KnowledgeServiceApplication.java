package iuh.fit.knowledgeservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;

import jakarta.annotation.PostConstruct;
import java.util.TimeZone;
import org.springframework.scheduling.annotation.EnableScheduling;
// Giai đoạn F3 (knowledge-w1-master-execution-plan-v1.0.md, N9) --
// @EnableScheduling cho KnowledgeOutboxPublisher (@Scheduled 1s) và
// KnowledgeOutboxCleanupJob (@Scheduled cron 3h sáng), đúng khuôn
// ConversationServiceApplication đã dùng thật trong repo.
@EnableFeignClients
@EnableScheduling
@SpringBootApplication
public class KnowledgeServiceApplication {

    @PostConstruct
    public void init() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
    }

    public static void main(String[] args) {
        SpringApplication.run(KnowledgeServiceApplication.class, args);
    }

}

