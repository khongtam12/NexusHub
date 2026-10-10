package iuh.fit.channelservice.dto.event;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InboundReactionChangedEvent {
    @JsonProperty("tenant_id") private String tenantId;
    @JsonProperty("target_channel_message_id") private String targetChannelMessageId;
    @JsonProperty("user_id") private String userId;
    @JsonProperty("user_name") private String userName;
    @JsonProperty("user_avatar") private String userAvatar;
    private String emoji;
    private String action;
}
