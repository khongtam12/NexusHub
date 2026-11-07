package iuh.fit.conversationservice.dto.request;

import iuh.fit.conversationservice.model.TicketPriority;
import iuh.fit.conversationservice.model.TicketStatus;
import lombok.Data;

import java.util.Map;

@Data
public class UpdateTicketRequest {
    private String title;
    private String description;
    private TicketPriority priority;
    private TicketStatus status;
    private Map<String, Object> fieldValues;
}
