package iuh.fit.channelservice.dto.chat;

import iuh.fit.channelservice.service.MediaSource;
import lombok.Builder;
import lombok.Value;

import java.util.Map;

@Value
@Builder
public class InboundAttachment {
    AttachmentKind kind;
    String fileName;
    String mimeType;
    Long sizeHint;
    MediaSource source;
    boolean persist;
    String displayUrl;
    @Builder.Default
    Map<String, Object> extraFields = Map.of();
}
