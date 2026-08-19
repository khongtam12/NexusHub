package iuh.fit.conversationservice.dto.request;

import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.model.StateTrigger;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateConversationStatusRequest {
    private ConversationStatus toStatus;
    private StateTrigger trigger;
    private String reason;
}
