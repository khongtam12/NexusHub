package iuh.fit.conversationservice.dto.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.time.Instant;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class MessageCreatedEvent {

    private String id;
    @JsonProperty("messageId")
    private String messageId;

    @JsonProperty("conversationId")
    private String conversationId;

    @JsonProperty("subject")
    private String subject;

    @JsonProperty("content")
    private String content;

    @JsonProperty("senderType")
    private String senderType;

    @JsonProperty("messageType")
    private String messageType;

    @JsonProperty("direction")
    private String direction;

    @JsonProperty("senderId")
    private String senderId;

    @JsonProperty("sentAt")
    private Instant sentAt;

    // QUAN TRỌNG: Phải dùng @JsonProperty để tránh lỗi Jackson + Lombok
    // Lombok sinh getter isInternal() → Jackson suy ra JSON key là "internal" (bỏ
    // prefix "is")
    // Nhưng Go gửi JSON key "isInternal" → cần @JsonProperty để map đúng
    @JsonProperty("isInternal")
    private Boolean isInternal;

    @JsonProperty("mentionedAgentIds")
    private List<String> mentionedAgentIds;
}
