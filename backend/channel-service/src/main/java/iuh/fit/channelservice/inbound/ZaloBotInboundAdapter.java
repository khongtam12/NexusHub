package iuh.fit.channelservice.inbound;

import iuh.fit.channelservice.dto.chat.AttachmentKind;
import iuh.fit.channelservice.dto.chat.ChatParticipant;
import iuh.fit.channelservice.dto.chat.InboundAttachment;
import iuh.fit.channelservice.dto.chat.InboundChatMessage;
import iuh.fit.channelservice.dto.zalobot.ZaloBotMessage;
import iuh.fit.channelservice.dto.zalobot.ZaloBotUpdate;
import iuh.fit.channelservice.dto.zalobot.ZaloBotUser;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.service.ChannelMediaStorage;
import iuh.fit.channelservice.util.ChannelMessageIds;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class ZaloBotInboundAdapter {

    public static final String EVENT_TEXT = "message.text.received";
    public static final String EVENT_IMAGE = "message.image.received";
    public static final String EVENT_STICKER = "message.sticker.received";
    public static final String EVENT_VOICE = "message.voice.received";
    public static final String EVENT_FILE = "message.file.received";
    public static final String EVENT_LINK = "message.link.received";
    public static final String UNSUPPORTED_CONTENT_PLACEHOLDER = "[Loại tin nhắn chưa hỗ trợ]";
    public static final String DEFAULT_GUEST_NAME = "Khách Zalo";

    private final ChannelMediaStorage mediaStorage;
    private final List<String> mediaHosts;

    public ZaloBotInboundAdapter(ChannelMediaStorage mediaStorage,
            @Value("${zalo-bot.media.allowed-hosts:zdn.vn,zadn.vn,dlfl.vn,zalo.me,zaloapp.com,zaloplatforms.com,zapps.me,zalo.vn}")
            String mediaHosts) {
        this.mediaStorage = mediaStorage;
        this.mediaHosts = Arrays.stream(mediaHosts.split(","))
                .map(String::trim)
                .filter(host -> !host.isEmpty())
                .toList();
    }

    public InboundChatMessage toMessage(TenantChannel channel, ZaloBotUpdate update) {
        ZaloBotMessage message = update.getMessage();
        ZaloBotUser sender = message.getFrom();
        String userId = sender.getId();
        String chatId = message.getChat() != null && notBlank(message.getChat().getId())
                ? message.getChat().getId() : userId;
        String eventName = update.getEventName();

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("source", "zalo_bot");
        payload.put("channelId", channel.getId());
        payload.put("chatId", chatId);
        if (notBlank(message.getMessageId())) {
            payload.put("zaloMessageId", message.getMessageId());
        }
        if (notBlank(message.getSticker())) {
            payload.put("stickerId", message.getSticker());
        }
        if (EVENT_LINK.equals(eventName) && notBlank(message.getLinkUrl())) {
            Map<String, Object> link = new LinkedHashMap<>();
            link.put("url", message.getLinkUrl());
            link.put("title", message.getTitle());
            link.put("description", message.getDescription());
            link.put("thumbnailUrl", message.getThumbnailUrl());
            payload.put("link", link);
        }

        List<InboundAttachment> attachments = attachmentsOf(eventName, message);
        return InboundChatMessage.builder()
                .channel(channel)
                .platformKey(ChannelMessageIds.ZALO_BOT)
                .externalEventId(message.getMessageId())
                .participant(participantOf(sender))
                .externalChatId(chatId)
                .platformRef(notBlank(message.getMessageId()) ? message.getMessageId() : null)
                .sentAt(message.getDate() != null ? Instant.ofEpochMilli(message.getDate()) : Instant.now())
                .text(textOf(eventName, message))
                .attachments(attachments)
                .payload(payload)
                .fallbackContent(fallbackContentOf(eventName, attachments))
                .build();
    }

    private List<InboundAttachment> attachmentsOf(String eventName, ZaloBotMessage message) {
        List<InboundAttachment> attachments = new ArrayList<>();
        if (eventName == null) {
            return attachments;
        }
        switch (eventName) {
            case EVENT_IMAGE -> addIfPresent(attachments, AttachmentKind.IMAGE, message.getPhotoUrl(),
                    "Ảnh từ Zalo.jpg", "image/jpeg", null);
            case EVENT_STICKER -> addIfPresent(attachments, AttachmentKind.STICKER,
                    firstNonBlank(message.getStickerUrl(), message.getUrl()), "Nhãn dán Zalo.png", "image/png", null);
            case EVENT_VOICE -> addIfPresent(attachments, AttachmentKind.AUDIO, message.getVoiceUrl(),
                    "Tin nhắn thoại Zalo.aac", "audio/aac", null);
            case EVENT_FILE -> addIfPresent(attachments, AttachmentKind.FILE, message.getFileUrl(),
                    notBlank(message.getFileName()) ? message.getFileName() : "Tệp từ Zalo",
                    "application/octet-stream", message.getFileSize());
            default -> {
            }
        }
        return attachments;
    }

    private void addIfPresent(List<InboundAttachment> attachments, AttachmentKind kind, String url, String fileName,
            String mimeType, Long sizeHint) {
        if (!notBlank(url)) {
            return;
        }
        attachments.add(InboundAttachment.builder()
                .kind(kind)
                .fileName(fileName)
                .mimeType(mimeType)
                .sizeHint(sizeHint)
                .source(mediaStorage.httpSource(url, mediaHosts))
                .persist(true)
                .build());
    }

    static String textOf(String eventName, ZaloBotMessage message) {
        if (notBlank(message.getText())) {
            return message.getText();
        }
        if (notBlank(message.getCaption())) {
            return message.getCaption();
        }
        if (EVENT_LINK.equals(eventName) && notBlank(message.getLinkUrl())) {
            return notBlank(message.getTitle())
                    ? message.getTitle().trim() + "\n" + message.getLinkUrl()
                    : message.getLinkUrl();
        }
        return null;
    }

    private static String fallbackContentOf(String eventName, List<InboundAttachment> attachments) {
        if (attachments.isEmpty()) {
            return EVENT_STICKER.equals(eventName) ? "[Sticker]" : UNSUPPORTED_CONTENT_PLACEHOLDER;
        }
        return switch (attachments.get(0).getKind()) {
            case IMAGE, STICKER -> "[Image]";
            case VIDEO -> "[Video]";
            case AUDIO -> "[Audio]";
            case FILE -> "[File]";
        };
    }

    private static ChatParticipant participantOf(ZaloBotUser sender) {
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("zaloBotUserId", sender.getId());
        return ChatParticipant.builder()
                .externalUserId(sender.getId())
                .guestId(sender.getId())
                .displayName(notBlank(sender.getDisplayName()) ? sender.getDisplayName().trim() : DEFAULT_GUEST_NAME)
                .contactAttributes(attributes)
                .build();
    }

    private static String firstNonBlank(String first, String second) {
        return notBlank(first) ? first : second;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
