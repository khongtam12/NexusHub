package iuh.fit.channelservice.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SaveMessageRequest {
    @JsonProperty("conversation_id")
    private String conversationId;

    @JsonProperty("sender_id")
    private String senderId;

    @JsonProperty("sender_name")
    private String senderName;

    @JsonProperty("sender_type")
    private String senderType;

    @JsonProperty("direction")
    private String direction;

    @JsonProperty("message_type")
    private String messageType; 

    @JsonProperty("content")
    private String content;
}
