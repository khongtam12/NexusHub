package iuh.fit.channelservice.dto.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

/**
 * Sự kiện message-service (Go) publish lên Redis topic
 * {@code conversation:last-message-topic} sau mỗi lần lưu tin nhắn.
 *
 * Lombok sinh getter {@code isInternal()} nên Jackson sẽ suy ra key "internal";
 * phải khai báo @JsonProperty để khớp key "isInternal" do Go gửi.
 */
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
}
