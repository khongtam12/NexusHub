package iuh.fit.conversationservice.dto.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ContactMergedEvent {
    private String tenantId;
    private String oldContactId;
    private String newContactId;
}
