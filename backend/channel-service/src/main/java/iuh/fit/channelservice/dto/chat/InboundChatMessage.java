package iuh.fit.channelservice.dto.chat;

import iuh.fit.channelservice.model.TenantChannel;
import lombok.Builder;
import lombok.Value;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Value
@Builder
public class InboundChatMessage {
    TenantChannel channel;
    String platformKey;
    String externalEventId;
    ChatParticipant participant;
    String externalChatId;
    String platformRef;
    Instant sentAt;
    String text;
    @Builder.Default
    List<InboundAttachment> attachments = List.of();
    String replyToPlatformRef;
    @Builder.Default
    Map<String, Object> payload = Map.of();
    String fallbackContent;
}
