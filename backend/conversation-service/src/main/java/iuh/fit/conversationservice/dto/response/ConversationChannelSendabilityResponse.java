package iuh.fit.conversationservice.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConversationChannelSendabilityResponse {
    private String conversationId;
    private Boolean canSend;
    private String status;
    private String reason;
}
