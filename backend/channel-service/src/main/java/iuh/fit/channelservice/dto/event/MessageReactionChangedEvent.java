package iuh.fit.channelservice.dto.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.*;

import java.util.List;
import java.util.Map;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class MessageReactionChangedEvent {
    private String type;
    private String messageId;
    private String conversationId;
    private String tenantId;
    private String userId;
    private String userName;
    private String userAvatar;
    private String senderType;
    private String emoji;
    private String action;
    private List<Map<String, Object>> reactions;
}
