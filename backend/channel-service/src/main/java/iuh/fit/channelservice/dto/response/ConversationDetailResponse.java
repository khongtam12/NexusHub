package iuh.fit.channelservice.dto.response;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.*;

/**
 * Chỉ giữ các trường channel-service cần để định tuyến tin nhắn ra kênh ngoài;
 * conversation-service trả về nhiều trường hơn và sẽ bị bỏ qua.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ConversationDetailResponse {
    private String id;
    private String tenantId;
    private String contactId;
    private String channelType;
    private String channelId;
}
