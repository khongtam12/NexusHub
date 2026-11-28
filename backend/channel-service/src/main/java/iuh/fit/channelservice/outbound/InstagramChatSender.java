package iuh.fit.channelservice.outbound;

import iuh.fit.channelservice.dto.event.MessageAttachmentEvent;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.service.InstagramService;
import iuh.fit.channelservice.util.ChannelMessageIds;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.function.IntConsumer;

@Component
@RequiredArgsConstructor
public class InstagramChatSender implements ChatChannelSender {

    private final InstagramService instagramService;

    @Override
    public ChannelType type() {
        return ChannelType.INSTAGRAM;
    }

    @Override
    public String displayName() {
        return "Instagram";
    }

    @Override
    public String platformKey() {
        return ChannelMessageIds.INSTAGRAM;
    }

    @Override
    public String sendText(TenantChannel channel, String recipientExternalId, String text,
            int alreadySentParts, IntConsumer onPartSent) {
        return instagramService.sendOutboundText(channel, recipientExternalId, text, alreadySentParts, onPartSent);
    }

    @Override
    public boolean supportsReactionSync() {
        return true;
    }

    @Override
    public void setReaction(TenantChannel channel, String recipientExternalId, String targetPlatformRef,
            String emojiOrNull) {
        instagramService.sendOutboundReaction(channel, recipientExternalId, targetPlatformRef, emojiOrNull);
    }

    @Override
    public boolean supportsAttachments() {
        return true;
    }

    @Override
    public String sendAttachments(TenantChannel channel, String recipientExternalId,
            List<MessageAttachmentEvent> attachments, int alreadySentAttachments, IntConsumer onAttachmentSent) {
        return instagramService.sendOutboundAttachments(channel, recipientExternalId, attachments,
                alreadySentAttachments, onAttachmentSent);
    }
}

