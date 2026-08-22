package iuh.fit.knowledgeservice.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

// POJO nội bộ (Spring ApplicationEvent qua publishEvent(Object), không cần
// extends ApplicationEvent -- đúng pattern taxonomy-service đang dùng cho
// AttributeDefinitionDeletedEvent). ContentChangedEventPublisher chuyển
// thành message RabbitMQ sau khi transaction commit.
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ContentChangedEvent {
    private String contentId;
    private String tenantId;
    private ContentChangedAction action;
    // Trạng thái finEnabled/copilotEnabled TẠI THỜI ĐIỂM action -- ai-service
    // tự quyết định index hay bỏ qua dựa vào 2 field này, không phải logic ở
    // knowledge-service (knowledge-epic2-ai-sync-plan-v0.1.md §2; copilotEnabled
    // thêm ở B0.5, knowledge-b0-index-sync-fix-plan-v0.1.md §4 -- trước đó cờ
    // này tồn tại trong DB nhưng không có tác dụng gì ở phía ai-service).
    private boolean finEnabled;
    private boolean copilotEnabled;
}
