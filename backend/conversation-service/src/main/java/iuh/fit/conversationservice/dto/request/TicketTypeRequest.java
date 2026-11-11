package iuh.fit.conversationservice.dto.request;

import iuh.fit.conversationservice.dto.common.TicketFieldDefinition;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class TicketTypeRequest {
    private String name;
    private String icon;
    private String description;
    private Boolean active;
    private List<TicketFieldDefinition> fields = new ArrayList<>();
}
