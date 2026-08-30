package iuh.fit.knowledgeservice.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Giai đoạn F1 (knowledge-w1-master-execution-plan-v1.0.md, N9) -- sao
 * nguyên khuôn {@code conversation-service/model/ConversationOutboxEvent.java},
 * rút gọn cột: knowledge-service chỉ có ĐÚNG 1 queue cố định
 * ({@code knowledge.content.changed}, RabbitMQConfig.java) cho MỌI loại thay
 * đổi content, không như conversation-service phải publish tới nhiều
 * routing key/exchange khác nhau tuỳ loại sự kiện -- nên không cần cột
 * {@code exchange}/{@code routingKey}/{@code workspaceId}/{@code aggregateType}.
 *
 * <p>Trọng tâm của outbox (F2): dòng này được ghi trong CHÍNH transaction
 * nghiệp vụ (KnowledgeContentService), không phải sau khi commit -- content
 * và event outbox cùng commit hoặc cùng rollback, không còn khoảng hở nơi
 * content đã lưu nhưng event bị mất nếu RabbitMQ chết đúng lúc đó.
 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "knowledge_outbox_events", indexes = {
        @Index(name = "idx_koutbox_status_retry", columnList = "status,next_retry_at,created_at"),
        @Index(name = "idx_koutbox_aggregate_id", columnList = "aggregate_id")
})
public class KnowledgeOutboxEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    // = KnowledgeContent.id -- tên cột "aggregate_id" giữ đúng thuật ngữ
    // outbox pattern (khuôn conversation-service), không phải "content_id".
    @Column(name = "aggregate_id", nullable = false)
    private String aggregateId;

    // ContentChangedAction.name() (PUBLISHED/ARCHIVED/DELETED) -- trùng lặp
    // với field "action" đã có trong payload JSON bên dưới, cố ý: cho phép
    // lọc/thống kê theo loại sự kiện mà không phải parse JSON mỗi dòng.
    @Column(name = "event_type", nullable = false)
    private String eventType;

    // JSON của ContentChangedEvent -- KnowledgeOutboxPublisher deserialize
    // lại thành đúng POJO đó trước khi gửi, KHÔNG gửi thẳng chuỗi này qua
    // RabbitTemplate (JacksonJsonMessageConverter sẽ mã hoá 2 lần: 1 lần
    // lúc build chuỗi này, 1 lần lúc convertAndSend serialize chính chuỗi
    // đó thành 1 JSON string literal -- ai-service nhận về sẽ parse ra
    // string thay vì object, mọi event coi như "malformed", bị nuốt âm
    // thầm).
    @Column(name = "payload", nullable = false, columnDefinition = "TEXT")
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private OutboxStatus status = OutboxStatus.PENDING;

    @Column(nullable = false)
    @Builder.Default
    private int attempts = 0;

    // Giai đoạn F -- ĐO THẬT lúc test rút dây (2026-08-29): 1 lần
    // `docker start` RabbitMQ trong môi trường này mất ~35-40s tới
    // "Server startup complete" (đo 2 lần độc lập: 07:08:01->07:08:42 ~41s,
    // 07:10:18->07:11:00 ~42s). maxAttempts=5 (khuôn conversation-service
    // gốc) cộng dồn backoff chỉ ~31s trước lần thử cuối -> event bị đánh
    // FAILED VĨNH VIỄN sớm hơn lúc Rabbit thật sự sẵn sàng 6-7 giây, tái
    // hiện được ở CẢ 2 lần thử độc lập, không phải ngẫu nhiên. 6 cho margin
    // ~2x (~62s cộng dồn trước lần thử cuối) so với thời gian khởi động
    // thật đã đo, không phải số đoán.
    @Column(name = "max_attempts", nullable = false)
    @Builder.Default
    private int maxAttempts = 6;

    @Column(name = "next_retry_at")
    private LocalDateTime nextRetryAt;

    @Column(name = "last_error", columnDefinition = "TEXT")
    private String lastError;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
        if (this.nextRetryAt == null) {
            this.nextRetryAt = this.createdAt;
        }
    }
}
