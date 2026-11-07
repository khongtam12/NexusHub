package iuh.fit.conversationservice.outbound.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OutboundMessageRequest {
    @JsonProperty("conversation_id")
    private String conversationId;
    @JsonProperty("tenant_id")
    private String tenantId;
    private String direction;
    @JsonProperty("sender_type")
    private String senderType;
    @JsonProperty("sender_id")
    private String senderId;
    @JsonProperty("sender_name")
    private String senderName;
    @JsonProperty("message_type")
    private String messageType;
    private String content;
    private Map<String, Object> payload;
}
