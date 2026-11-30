package iuh.fit.channelservice.outbound;

import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.dto.event.MessageAttachmentEvent;
import iuh.fit.channelservice.service.FacebookService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.IntConsumer;

@Component
@RequiredArgsConstructor
public class FacebookChatSender implements ChatChannelSender {

    private final FacebookService facebookService;

    @Override
    public ChannelType type() {
        return ChannelType.FB_MESSENGER;
    }

    @Override
    public String displayName() {
        return "Facebook Messenger";
    }

    @Override
    public String sendText(TenantChannel channel, String recipientExternalId, String text,
            int alreadySentParts, IntConsumer onPartSent) {
        return facebookService.sendOutboundText(channel, recipientExternalId, text, alreadySentParts, onPartSent);
    }

    @Override
    public String sendText(TenantChannel channel, String recipientExternalId, String text,
            int alreadySentParts, IntConsumer onPartSent, String replyToPlatformMessageId) {
        return facebookService.sendOutboundText(channel, recipientExternalId, text, alreadySentParts, onPartSent,
                replyToPlatformMessageId);
    }

    @Override
    public boolean supportsAttachments() {
        return true;
    }

    @Override
    public boolean supportsPrivateImages() {
        return true;
    }

    @Override
    public void sendPrivateImages(TenantChannel channel, String recipient, String text, String replyTo,
            List<MessageAttachmentEvent> attachments, int alreadySent, Function<MessageAttachmentEvent, String> sign,
            BiConsumer<Integer, String> onPartSent) {
        facebookService.sendPrivateOutbound(channel, recipient, text, replyTo, attachments, alreadySent, sign, onPartSent);
    }

    @Override
    public String sendAttachments(TenantChannel channel, String recipientExternalId,
            List<MessageAttachmentEvent> attachments, int alreadySentAttachments, IntConsumer onAttachmentSent) {
        return facebookService.sendOutboundAttachments(channel, recipientExternalId, attachments,
                alreadySentAttachments, onAttachmentSent);
    }
}
