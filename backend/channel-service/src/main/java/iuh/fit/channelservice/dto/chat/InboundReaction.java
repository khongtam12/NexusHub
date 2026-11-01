package iuh.fit.channelservice.dto.chat;

import iuh.fit.channelservice.model.TenantChannel;
import lombok.Builder;
import lombok.Value;

import java.util.List;

@Value
@Builder
public class InboundReaction {
    TenantChannel channel;
    String platformKey;
    String externalEventId;
    ChatParticipant participant;
    String targetPlatformRef;
    @Builder.Default
    List<String> added = List.of();
    @Builder.Default
    List<String> removed = List.of();
}
