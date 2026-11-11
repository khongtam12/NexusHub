package iuh.fit.conversationservice.dto.response;

import iuh.fit.conversationservice.dto.common.TicketFieldDefinition;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TicketTypeResponse {
    private String id;
    private String name;
    private String icon;
    private String description;
    private boolean active;
    private List<TicketFieldDefinition> fields;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
