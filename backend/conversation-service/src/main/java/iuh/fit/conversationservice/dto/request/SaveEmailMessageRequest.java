package iuh.fit.conversationservice.dto.request;

import iuh.fit.conversationservice.dto.event.EmailAttachmentDto;
import lombok.Builder;
import lombok.Data;

import java.util.List;
import java.util.Map;
import java.time.Instant;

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
    private Instant receivedAt;
    private String content;
    private String contentHtml;

    private String channelMessageId;
    private String rawEmailStorageKey;
    private String rawEmailUrl;
    private List<EmailAttachmentDto> attachments;
    private Map<String, Object> payload;
}
