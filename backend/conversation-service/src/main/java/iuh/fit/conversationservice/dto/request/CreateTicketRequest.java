package iuh.fit.conversationservice.dto.request;

import iuh.fit.conversationservice.model.TicketPriority;
import iuh.fit.conversationservice.model.TicketStatus;
import lombok.Data;

import java.util.LinkedHashMap;
import java.util.Map;

@Data
public class CreateTicketRequest {
    private String typeId;
    private String title;
    private String description;
    private TicketPriority priority;
    private TicketStatus status;
    private Map<String, Object> fieldValues = new LinkedHashMap<>();
}
