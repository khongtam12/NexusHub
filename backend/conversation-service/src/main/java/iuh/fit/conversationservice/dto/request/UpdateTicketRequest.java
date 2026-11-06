package iuh.fit.conversationservice.dto.request;

import iuh.fit.conversationservice.model.TicketPriority;
import iuh.fit.conversationservice.model.TicketStatus;
import lombok.Data;

import java.util.Map;

/** Sửa ticket: trường nào null thì giữ nguyên. fieldValues (nếu có) thay toàn bộ giá trị trường tuỳ chỉnh. */
@Data
public class UpdateTicketRequest {
    private String title;
    /** Chuỗi rỗng để xoá mô tả. */
    private String description;
    private TicketPriority priority;
    private TicketStatus status;
    private Map<String, Object> fieldValues;
}
