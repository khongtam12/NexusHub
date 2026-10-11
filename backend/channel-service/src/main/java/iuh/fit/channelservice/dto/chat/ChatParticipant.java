package iuh.fit.channelservice.dto.chat;

import lombok.Builder;
import lombok.Value;

import java.util.Map;

@Value
@Builder
public class ChatParticipant {
    String externalUserId;
    String guestId;
    String displayName;
    String avatarUrl;
    @Builder.Default
    Map<String, Object> contactAttributes = Map.of();
}
