package iuh.fit.channelservice.dto.request;

import lombok.*;

import java.util.List;
import java.util.Map;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WidgetMessageRequest {
    private String clientMessageId;
    private String channelId;
    private String appId;
    private String guestId;
    private String visitorToken;
    private String guestName;
    private String guestEmail;
    private String content;
    private String messageType;
    private Map<String, Object> reply;
    /** Legacy: files named by the browser. Ignored once private attachments are enabled. */
    private List<Map<String, Object>> attachments;
    /** Tokens returned by POST /public/widget/attachments, one per file. */
    private List<String> attachmentTokens;
}
