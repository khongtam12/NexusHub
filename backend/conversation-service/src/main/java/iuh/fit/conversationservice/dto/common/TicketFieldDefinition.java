package iuh.fit.conversationservice.dto.common;

import iuh.fit.conversationservice.model.TicketFieldType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TicketFieldDefinition {
    private String key;
    private String label;
    private TicketFieldType type;
    private boolean required;
    @Builder.Default
    private List<String> options = new ArrayList<>();
}
