package iuh.fit.channelservice.outbound;

import iuh.fit.channelservice.dto.event.MessageAttachmentEvent;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.service.ZaloBotService;
import iuh.fit.channelservice.util.ChannelMessageIds;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.function.IntConsumer;

@Component
@RequiredArgsConstructor
public class ZaloBotChatSender implements ChatChannelSender {

    private final ZaloBotService zaloBotService;

    @Override
    public ChannelType type() {
        return ChannelType.ZALO_BOT;
    }

    @Override
    public String displayName() {
        return "Zalo Bot";
    }

    @Override
    public String platformKey() {
        return ChannelMessageIds.ZALO_BOT;
    }

    @Override
    public String sendText(TenantChannel channel, String recipientExternalId, String text,
            int alreadySentParts, IntConsumer onPartSent) {
        return zaloBotService.sendOutboundText(channel, recipientExternalId, text, alreadySentParts, onPartSent);
    }

    @Override
    public boolean supportsAttachments() {
        return true;
    }

    @Override
    public boolean supportsPrivateAttachmentBytes() {
        return true;
    }

    @Override
    public String sendAttachments(TenantChannel channel, String recipientExternalId,
            List<MessageAttachmentEvent> attachments, int alreadySentAttachments, IntConsumer onAttachmentSent) {
        return zaloBotService.sendOutboundAttachments(channel, recipientExternalId, attachments, null,
                alreadySentAttachments, onAttachmentSent);
    }

    @Override
    public boolean supportsCaption(String text, List<MessageAttachmentEvent> attachments) {
        return ZaloBotService.fitsCaption(text, attachments);
    }

    @Override
    public String sendAttachmentsWithCaption(TenantChannel channel, String recipientExternalId,
            List<MessageAttachmentEvent> attachments, String caption, int alreadySentAttachments,
            IntConsumer onAttachmentSent) {
        return zaloBotService.sendOutboundAttachments(channel, recipientExternalId, attachments, caption,
                alreadySentAttachments, onAttachmentSent);
    }
}
