package iuh.fit.conversationservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InboxDeactivationImpactResponse {
    private String inboxId;
    private String inboxName;

    @JsonProperty("isDefault")
    private boolean isDefault;

    @JsonProperty("isArchived")
    private boolean isArchived;

    private long openConversationCount;
    private int mappedChannelCount;
    private String defaultInboxId;
    private String defaultInboxName;
}

