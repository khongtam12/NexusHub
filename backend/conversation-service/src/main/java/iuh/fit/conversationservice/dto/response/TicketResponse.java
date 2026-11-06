package iuh.fit.conversationservice.dto.response;

import iuh.fit.conversationservice.model.TicketPriority;
import iuh.fit.conversationservice.model.TicketSource;
import iuh.fit.conversationservice.model.TicketStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TicketResponse {
    private String id;
    private String conversationId;
    private long number;
    private String typeId;
    private String typeName;
    private String typeIcon;
    private String title;
    private String description;
    private TicketStatus status;
    private TicketPriority priority;
    private Map<String, Object> fieldValues;
    /** Key các trường bắt buộc chưa có giá trị (ví dụ ticket tạo tự động từ email). */
    private List<String> missingRequiredFields;
    private TicketSource source;
    private String createdBy;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant resolvedAt;
}
