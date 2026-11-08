package iuh.fit.channelservice.inbound;

import iuh.fit.channelservice.client.TelegramApiClient;
import iuh.fit.channelservice.dto.chat.AttachmentKind;
import iuh.fit.channelservice.dto.chat.ChatParticipant;
import iuh.fit.channelservice.dto.chat.InboundAttachment;
import iuh.fit.channelservice.dto.chat.InboundChatMessage;
import iuh.fit.channelservice.dto.chat.InboundReaction;
import iuh.fit.channelservice.dto.telegram.TelegramChat;
import iuh.fit.channelservice.dto.telegram.TelegramContact;
import iuh.fit.channelservice.dto.telegram.TelegramDice;
import iuh.fit.channelservice.dto.telegram.TelegramFile;
import iuh.fit.channelservice.dto.telegram.TelegramLocation;
import iuh.fit.channelservice.dto.telegram.TelegramMessage;
import iuh.fit.channelservice.dto.telegram.TelegramMessageReactionUpdated;
import iuh.fit.channelservice.dto.telegram.TelegramPhotoSize;
import iuh.fit.channelservice.dto.telegram.TelegramPoll;
import iuh.fit.channelservice.dto.telegram.TelegramPollOption;
import iuh.fit.channelservice.dto.telegram.TelegramReactionType;
import iuh.fit.channelservice.dto.telegram.TelegramSticker;
import iuh.fit.channelservice.dto.telegram.TelegramUpdate;
import iuh.fit.channelservice.dto.telegram.TelegramUser;
import iuh.fit.channelservice.dto.telegram.TelegramVenue;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.service.TelegramService;
import iuh.fit.channelservice.util.ChannelMessageIds;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class TelegramInboundAdapter {

    public static final String UNSUPPORTED_CONTENT_PLACEHOLDER = "[Loại tin nhắn chưa hỗ trợ]";
    public static final String DEFAULT_GUEST_NAME = "Khách vãng lai";

    private final TelegramApiClient telegramApiClient;
    private final long maxDownloadBytes;

    public TelegramInboundAdapter(TelegramApiClient telegramApiClient,
            @Value("${telegram.media.max-download-bytes:20971520}") long maxDownloadBytes) {
        this.telegramApiClient = telegramApiClient;
        this.maxDownloadBytes = maxDownloadBytes;
    }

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
        if (notBlank(message.getMediaGroupId())) {
            payload.put("mediaGroupId", message.getMediaGroupId());
        }
        TelegramSticker sticker = message.getSticker();
        if (sticker != null) {
            if (notBlank(sticker.getEmoji())) {
                payload.put("stickerEmoji", sticker.getEmoji());
            }
            if (notBlank(sticker.getSetName())) {
                payload.put("stickerSetName", sticker.getSetName());
            }
        }
        putStructuredContent(payload, message);

        List<InboundAttachment> attachments = attachmentsOf(channel, message);
        return InboundChatMessage.builder()
                .channel(channel)
                .platformKey(ChannelMessageIds.TELEGRAM)
                .externalEventId(update.getUpdateId() != null ? String.valueOf(update.getUpdateId()) : null)
                .participant(participantOf(sender))
                .externalChatId(chatId)
                .platformRef(platformRef)
                .sentAt(message.getDate() != null ? Instant.ofEpochSecond(message.getDate()) : Instant.now())
                .text(textOf(message))
                .replyToPlatformRef(message.getReplyToMessage() != null
                        ? platformRef(chatId, message.getReplyToMessage().getMessageId())
                        : null)
                .attachments(attachments)
                .payload(payload)
                .fallbackContent(fallbackContentOf(attachments, sticker))
                .build();
    }

    private List<InboundAttachment> attachmentsOf(TenantChannel channel, TelegramMessage message) {
        String botToken = botTokenOf(channel);
        List<InboundAttachment> attachments = new ArrayList<>();
        TelegramPhotoSize photo = largestPhoto(message.getPhoto());
        if (photo != null) {
            attachments.add(attachment(botToken, AttachmentKind.IMAGE, photo.getFileId(), photo.getFileSize(),
                    "Ảnh từ Telegram.jpg", "image/jpeg"));
        }
        if (message.getAnimation() != null) {
            attachments.add(fileAttachment(botToken, AttachmentKind.VIDEO, message.getAnimation(),
                    "GIF từ Telegram.mp4", "video/mp4"));
        } else if (message.getDocument() != null) {
            TelegramFile document = message.getDocument();
            attachments.add(fileAttachment(botToken, AttachmentKind.fromMimeType(document.getMimeType()), document,
                    "Tệp từ Telegram", "application/octet-stream"));
        }
        if (message.getVideo() != null) {
            attachments.add(fileAttachment(botToken, AttachmentKind.VIDEO, message.getVideo(),
                    "Video từ Telegram.mp4", "video/mp4"));
        }
        if (message.getVideoNote() != null) {
            attachments.add(fileAttachment(botToken, AttachmentKind.VIDEO, message.getVideoNote(),
                    "Video tròn từ Telegram.mp4", "video/mp4"));
        }
        if (message.getVoice() != null) {
            attachments.add(fileAttachment(botToken, AttachmentKind.AUDIO, message.getVoice(),
                    "Tin nhắn thoại.ogg", "audio/ogg"));
        }
        if (message.getAudio() != null) {
            attachments.add(fileAttachment(botToken, AttachmentKind.AUDIO, message.getAudio(),
                    "Âm thanh từ Telegram.mp3", "audio/mpeg"));
        }
        InboundAttachment sticker = stickerAttachment(botToken, message.getSticker());
        if (sticker != null) {
            attachments.add(sticker);
        }
        return attachments;
    }

    private InboundAttachment stickerAttachment(String botToken, TelegramSticker sticker) {
        if (sticker == null) {
            return null;
        }
        boolean animated = Boolean.TRUE.equals(sticker.getIsAnimated()) || Boolean.TRUE.equals(sticker.getIsVideo());
        if (!animated && notBlank(sticker.getFileId())) {
            return attachment(botToken, AttachmentKind.STICKER, sticker.getFileId(), sticker.getFileSize(),
                    "Nhãn dán Telegram.webp", "image/webp");
        }
        TelegramPhotoSize thumbnail = sticker.getThumbnail();
        if (thumbnail != null && notBlank(thumbnail.getFileId())) {
            return attachment(botToken, AttachmentKind.STICKER, thumbnail.getFileId(), thumbnail.getFileSize(),
                    "Nhãn dán Telegram.webp", "image/webp");
        }
        return null;
    }

    private InboundAttachment fileAttachment(String botToken, AttachmentKind kind, TelegramFile file,
            String defaultFileName, String defaultMimeType) {
        return attachment(botToken, kind, file.getFileId(), file.getFileSize(),
                notBlank(file.getFileName()) ? file.getFileName() : defaultFileName,
                notBlank(file.getMimeType()) ? file.getMimeType() : defaultMimeType);
    }

    private InboundAttachment attachment(String botToken, AttachmentKind kind, String fileId, Long fileSize,
            String fileName, String mimeType) {
        return InboundAttachment.builder()
                .kind(kind)
                .fileName(fileName)
                .mimeType(mimeType)
                .sizeHint(fileSize)
                .source(new TelegramFileSource(telegramApiClient, botToken, fileId, fileSize, maxDownloadBytes))
                .persist(true)
                .build();
    }

    static TelegramPhotoSize largestPhoto(List<TelegramPhotoSize> sizes) {
        if (sizes == null || sizes.isEmpty()) {
            return null;
        }
        return sizes.stream()
                .filter(size -> size != null && notBlank(size.getFileId()))
                .max(Comparator.comparingLong(TelegramInboundAdapter::pixelCount)
                        .thenComparingLong(size -> size.getFileSize() != null ? size.getFileSize() : 0L))
                .orElse(null);
    }

    private static long pixelCount(TelegramPhotoSize size) {
        long width = size.getWidth() != null ? size.getWidth() : 0;
        long height = size.getHeight() != null ? size.getHeight() : 0;
        return width * height;
    }

    private static String fallbackContentOf(List<InboundAttachment> attachments, TelegramSticker sticker) {
        if (attachments.isEmpty()) {
            if (sticker != null && notBlank(sticker.getEmoji())) {
                return sticker.getEmoji();
            }
            return UNSUPPORTED_CONTENT_PLACEHOLDER;
        }
        return switch (attachments.get(0).getKind()) {
            case IMAGE, STICKER -> "[Image]";
            case VIDEO -> "[Video]";
            case AUDIO -> "[Audio]";
            case FILE -> "[File]";
        };
    }

    private static String botTokenOf(TenantChannel channel) {
        Map<String, Object> config = channel.getConfig();
        Object token = config != null ? config.get(TelegramService.CONFIG_BOT_TOKEN) : null;
        return token != null ? String.valueOf(token) : null;
    }

    public InboundReaction toReaction(TenantChannel channel, TelegramUpdate update) {
        TelegramMessageReactionUpdated reaction = update.getMessageReaction();
        TelegramUser user = reaction.getUser();
        String chatId = reaction.getChat() != null && reaction.getChat().getId() != null
                ? String.valueOf(reaction.getChat().getId())
                : String.valueOf(user.getId());
        List<String> before = emojisOf(reaction.getOldReaction());
        List<String> after = emojisOf(reaction.getNewReaction());
        return InboundReaction.builder()
                .channel(channel)
                .platformKey(ChannelMessageIds.TELEGRAM)
                .externalEventId(update.getUpdateId() != null ? String.valueOf(update.getUpdateId()) : null)
                .participant(participantOf(user))
                .targetPlatformRef(platformRef(chatId, reaction.getMessageId()))
                .added(after.stream().filter(emoji -> !before.contains(emoji)).toList())
                .removed(before.stream().filter(emoji -> !after.contains(emoji)).toList())
                .build();
    }

    static List<String> emojisOf(List<TelegramReactionType> reactions) {
        if (reactions == null) {
            return List.of();
        }
        return reactions.stream()
                .filter(reaction -> reaction != null && TelegramReactionType.TYPE_EMOJI.equals(reaction.getType())
                        && notBlank(reaction.getEmoji()))
                .map(TelegramReactionType::getEmoji)
                .distinct()
                .toList();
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
        return structuredTextOf(message);
    }

    static String structuredTextOf(TelegramMessage message) {
        TelegramVenue venue = message.getVenue();
        if (venue != null) {
            String place = joinNonBlank(", ", venue.getTitle(), venue.getAddress());
            String map = mapLinkOf(venue.getLocation());
            return "Địa điểm: " + (place.isEmpty() ? "không rõ" : place) + (map != null ? " — " + map : "");
        }
        TelegramLocation location = message.getLocation();
        if (location != null && location.getLatitude() != null && location.getLongitude() != null) {
            return "Vị trí: " + coordinatesOf(location) + " — " + mapLinkOf(location);
        }
        TelegramContact contact = message.getContact();
        if (contact != null) {
            String name = joinNonBlank(" ", contact.getFirstName(), contact.getLastName());
            return "Danh bạ: " + joinNonBlank(" — ", name, contact.getPhoneNumber());
        }
        TelegramPoll poll = message.getPoll();
        if (poll != null) {
            StringBuilder text = new StringBuilder("Bình chọn: ")
                    .append(notBlank(poll.getQuestion()) ? poll.getQuestion() : "");
            if (poll.getOptions() != null) {
                for (TelegramPollOption option : poll.getOptions()) {
                    if (option != null && notBlank(option.getText())) {
                        text.append("\n- ").append(option.getText());
                    }
                }
            }
            return text.toString();
        }
        TelegramDice dice = message.getDice();
        if (dice != null) {
            return joinNonBlank(" ", dice.getEmoji(), dice.getValue() != null ? String.valueOf(dice.getValue()) : null);
        }
        return null;
    }

    private static void putStructuredContent(Map<String, Object> payload, TelegramMessage message) {
        TelegramVenue venue = message.getVenue();
        TelegramLocation location = venue != null && venue.getLocation() != null ? venue.getLocation()
                : message.getLocation();
        if (location != null) {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("latitude", location.getLatitude());
            values.put("longitude", location.getLongitude());
            payload.put("location", values);
        }
        if (venue != null) {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("title", venue.getTitle());
            values.put("address", venue.getAddress());
            payload.put("venue", values);
        }
        TelegramContact contact = message.getContact();
        if (contact != null) {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("phoneNumber", contact.getPhoneNumber());
            values.put("firstName", contact.getFirstName());
            values.put("lastName", contact.getLastName());
            values.put("userId", contact.getUserId());
            payload.put("contact", values);
        }
        TelegramPoll poll = message.getPoll();
        if (poll != null) {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("id", poll.getId());
            values.put("question", poll.getQuestion());
            values.put("options", poll.getOptions() == null ? List.of() : poll.getOptions().stream()
                    .filter(option -> option != null && option.getText() != null)
                    .map(TelegramPollOption::getText)
                    .toList());
            values.put("type", poll.getType());
            payload.put("poll", values);
        }
        TelegramDice dice = message.getDice();
        if (dice != null) {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("emoji", dice.getEmoji());
            values.put("value", dice.getValue());
            payload.put("dice", values);
        }
    }

    private static String coordinatesOf(TelegramLocation location) {
        return BigDecimal.valueOf(location.getLatitude()).toPlainString() + ","
                + BigDecimal.valueOf(location.getLongitude()).toPlainString();
    }

    private static String mapLinkOf(TelegramLocation location) {
        if (location == null || location.getLatitude() == null || location.getLongitude() == null) {
            return null;
        }
        return "https://maps.google.com/?q=" + coordinatesOf(location);
    }

    private static String joinNonBlank(String separator, String... values) {
        StringBuilder joined = new StringBuilder();
        for (String value : values) {
            if (notBlank(value)) {
                if (joined.length() > 0) {
                    joined.append(separator);
                }
                joined.append(value.trim());
            }
        }
        return joined.toString();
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
