package iuh.fit.conversationservice.dto.request;

import lombok.Builder;
import lombok.Data;

import java.util.Map;

@Data
@Builder
public class SaveEmailMessageRequest {
    private String conversationId;
    private String tenantId;
    private String direction;
    private String senderType;
    private String senderId;
    private String senderName;
    private String messageType;
    private String content;
    private String channelMessageId;
    private Map<String, Object> payload;
}
