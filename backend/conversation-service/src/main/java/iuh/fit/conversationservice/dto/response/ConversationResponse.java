package iuh.fit.conversationservice.dto.response;

import iuh.fit.conversationservice.model.ConversationStatus;
import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConversationResponse {
    private String id;
    private String contactId;
    private String channelType;
    private ConversationStatus status;
    private String assignedAgentId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime closedAt;
    private Boolean isSpam;
    private String lastReadMessageId;
    private LocalDateTime lastHandoffAt;
}
