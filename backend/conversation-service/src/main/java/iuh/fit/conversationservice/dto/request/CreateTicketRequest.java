package iuh.fit.conversationservice.dto.request;

import iuh.fit.conversationservice.model.TicketPriority;
import iuh.fit.conversationservice.model.TicketStatus;
import lombok.Data;

import java.util.LinkedHashMap;
import java.util.Map;

/** Chuyển hội thoại thành ticket. status bỏ trống thì tự chọn theo hội thoại (xem TicketService). */
@Data
public class CreateTicketRequest {
    private String typeId;
    private String title;
    private String description;
    private TicketPriority priority;
    private TicketStatus status;
    private Map<String, Object> fieldValues = new LinkedHashMap<>();
}
