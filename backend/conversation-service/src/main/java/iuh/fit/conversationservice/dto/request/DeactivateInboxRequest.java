package iuh.fit.conversationservice.dto.request;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeactivateInboxRequest {
    private boolean isArchived;
    private Boolean transferOpenConversations;
    private String targetInboxId;
}

