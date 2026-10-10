package iuh.fit.channelservice.dto.response;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WidgetMessageResponse {
    private String clientMessageId;
    private String status;
    private String conversationId;
    private String messageId;
    private String content;
    private String senderType; // CUSTOMER | AGENT
    private String sentAt;
}
