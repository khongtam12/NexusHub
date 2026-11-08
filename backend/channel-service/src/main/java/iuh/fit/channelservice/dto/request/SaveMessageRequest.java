package iuh.fit.channelservice.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SaveMessageRequest {
    @JsonProperty("conversation_id")
    private String conversationId;

    @JsonProperty("tenant_id")
    private String tenantId;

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

    @JsonProperty("channel_message_id")
    private String channelMessageId;

    @JsonProperty("sent_at")
    private Instant sentAt;

    @JsonProperty("payload")
    private Map<String, Object> payload;

    @JsonProperty("reply")
    private Map<String, Object> reply;

    @JsonProperty("attachments")
    private List<Map<String, Object>> attachments;

}
