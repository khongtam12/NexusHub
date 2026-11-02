package iuh.fit.channelservice.dto.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.util.List;
import java.util.Map;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class MessageCreatedEvent {

    private String id;

    @JsonProperty("messageId")
    private String messageId;

    @JsonProperty("conversationId")
    private String conversationId;

    @JsonProperty("tenantId")
    private String tenantId;

    @JsonProperty("content")
    private String content;

    @JsonProperty("senderType")
    private String senderType;

    @JsonProperty("senderId")
    private String senderId;

    @JsonProperty("isInternal")
    private Boolean isInternal;

    @JsonProperty("messageType")
    private String messageType;

    @JsonProperty("attachmentCount")
    private Integer attachmentCount;

    @JsonProperty("attachments")
    private List<MessageAttachmentEvent> attachments;

    @JsonProperty("payload")
    private Map<String, Object> payload;

    @JsonProperty("reply")
    private MessageReplyEvent reply;
}
