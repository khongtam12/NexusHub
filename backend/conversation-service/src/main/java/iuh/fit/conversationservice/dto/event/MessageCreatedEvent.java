package iuh.fit.conversationservice.dto.event;

import lombok.*;
import java.time.OffsetDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class MessageCreatedEvent {
    private String conversationId;
    private String content;
    private String senderType;
    private String senderId;
    private OffsetDateTime sentAt;
}
