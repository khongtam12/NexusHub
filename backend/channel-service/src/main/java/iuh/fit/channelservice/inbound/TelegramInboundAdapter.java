package iuh.fit.channelservice.inbound;

import iuh.fit.channelservice.dto.chat.ChatParticipant;
import iuh.fit.channelservice.dto.chat.InboundChatMessage;
import iuh.fit.channelservice.dto.telegram.TelegramChat;
import iuh.fit.channelservice.dto.telegram.TelegramMessage;
import iuh.fit.channelservice.dto.telegram.TelegramUpdate;
import iuh.fit.channelservice.dto.telegram.TelegramUser;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.util.ChannelMessageIds;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class TelegramInboundAdapter {

    public static final String UNSUPPORTED_CONTENT_PLACEHOLDER = "[Loại tin nhắn chưa hỗ trợ]";
    public static final String DEFAULT_GUEST_NAME = "Khách vãng lai";

    public InboundChatMessage toMessage(TenantChannel channel, TelegramUpdate update) {
        TelegramMessage message = update.getMessage();
        TelegramUser sender = message.getFrom();
        String userId = String.valueOf(sender.getId());
        String chatId = chatIdOf(message, userId);
        String platformRef = platformRef(chatId, message.getMessageId());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("source", "telegram");
        payload.put("channelId", channel.getId());
        payload.put("chatId", chatId);
        if (message.getMessageId() != null) {
            payload.put("telegramMessageId", message.getMessageId());
        }

        return InboundChatMessage.builder()
                .channel(channel)
                .platformKey(ChannelMessageIds.TELEGRAM)
                .externalEventId(update.getUpdateId() != null ? String.valueOf(update.getUpdateId()) : null)
                .participant(participantOf(sender))
                .externalChatId(chatId)
                .platformRef(platformRef)
                .text(textOf(message))
                .replyToPlatformRef(message.getReplyToMessage() != null
                        ? platformRef(chatId, message.getReplyToMessage().getMessageId())
                        : null)
                .payload(payload)
                .fallbackContent(UNSUPPORTED_CONTENT_PLACEHOLDER)
                .build();
    }

    public static String platformRef(String chatId, Long messageId) {
        if (chatId == null || chatId.isBlank() || messageId == null) {
            return null;
        }
        return chatId + ":" + messageId;
    }

    private ChatParticipant participantOf(TelegramUser sender) {
        String userId = String.valueOf(sender.getId());
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("telegramUserId", userId);
        if (notBlank(sender.getUsername())) {
            attributes.put("telegramUsername", sender.getUsername());
        }
        if (notBlank(sender.getLanguageCode())) {
            attributes.put("telegramLanguageCode", sender.getLanguageCode());
        }
        return ChatParticipant.builder()
                .externalUserId(userId)
                .guestId(userId)
                .displayName(displayNameOf(sender))
                .contactAttributes(attributes)
                .build();
    }

    private String textOf(TelegramMessage message) {
        if (notBlank(message.getText())) {
            return message.getText();
        }
        if (notBlank(message.getCaption())) {
            return message.getCaption();
        }
        return null;
    }

    static String displayNameOf(TelegramUser sender) {
        StringBuilder name = new StringBuilder();
        if (notBlank(sender.getFirstName())) {
            name.append(sender.getFirstName().trim());
        }
        if (notBlank(sender.getLastName())) {
            if (name.length() > 0) {
                name.append(' ');
            }
            name.append(sender.getLastName().trim());
        }
        if (name.length() > 0) {
            return name.toString();
        }
        if (notBlank(sender.getUsername())) {
            return sender.getUsername();
        }
        return DEFAULT_GUEST_NAME;
    }

    private String chatIdOf(TelegramMessage message, String fallbackUserId) {
        TelegramChat chat = message.getChat();
        return chat != null && chat.getId() != null ? String.valueOf(chat.getId()) : fallbackUserId;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
