package iuh.fit.channelservice.outbound;

import iuh.fit.channelservice.client.TelegramReactions;
import iuh.fit.channelservice.dto.event.MessageAttachmentEvent;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.service.TelegramService;
import iuh.fit.channelservice.util.ChannelMessageIds;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.function.IntConsumer;

@Component
@RequiredArgsConstructor
public class TelegramChatSender implements ChatChannelSender {

    private final TelegramService telegramService;

    @Override
    public ChannelType type() {
        return ChannelType.TELEGRAM;
    }

    @Override
    public String displayName() {
        return "Telegram";
    }

    @Override
    public String platformKey() {
        return ChannelMessageIds.TELEGRAM;
    }

    @Override
    public String sendText(TenantChannel channel, String recipientExternalId, String text,
            int alreadySentParts, IntConsumer onPartSent) {
        return sendText(channel, recipientExternalId, text, alreadySentParts, onPartSent, null);
    }

    @Override
    public String sendText(TenantChannel channel, String recipientExternalId, String text,
            int alreadySentParts, IntConsumer onPartSent, String replyToPlatformMessageId) {
        return telegramService.sendOutboundText(channel, recipientExternalId, text, alreadySentParts, onPartSent,
                replyMessageIdInChat(recipientExternalId, replyToPlatformMessageId));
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
        return telegramService.sendOutboundAttachments(channel, recipientExternalId, attachments,
                alreadySentAttachments, onAttachmentSent);
    }

    @Override
    public boolean supportsReactionSync() {
        return true;
    }

    @Override
    public String normalizeReaction(String emoji) {
        return TelegramReactions.normalize(emoji);
    }

    @Override
    public void setReaction(TenantChannel channel, String recipientExternalId, String targetPlatformRef,
            String emojiOrNull) {
        Long messageId = replyMessageIdInChat(recipientExternalId, targetPlatformRef);
        if (messageId == null) {
            return;
        }
        telegramService.sendOutboundReaction(channel, recipientExternalId, messageId, emojiOrNull);
    }

    static Long replyMessageIdInChat(String chatId, String platformRef) {
        if (chatId == null || platformRef == null) {
            return null;
        }
        int separator = platformRef.lastIndexOf(':');
        if (separator <= 0 || !chatId.equals(platformRef.substring(0, separator))) {
            return null;
        }
        try {
            return Long.parseLong(platformRef.substring(separator + 1));
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
