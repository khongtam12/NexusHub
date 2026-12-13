package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.ZaloBotApiClient;
import iuh.fit.channelservice.dto.chat.MediaContent;
import iuh.fit.channelservice.dto.event.MessageAttachmentEvent;
import iuh.fit.channelservice.dto.response.ZaloBotConnectionResponse;
import iuh.fit.channelservice.dto.zalobot.ZaloBotInfo;
import iuh.fit.channelservice.dto.zalobot.ZaloBotMessage;
import iuh.fit.channelservice.dto.zalobot.ZaloBotSentMessage;
import iuh.fit.channelservice.dto.zalobot.ZaloBotUpdate;
import iuh.fit.channelservice.dto.zalobot.ZaloBotWebhookInfo;
import iuh.fit.channelservice.dto.zalobot.ZaloBotWebhookVerification;
import iuh.fit.channelservice.exception.InvalidWebhookSecretException;
import iuh.fit.channelservice.exception.MediaTransferException;
import iuh.fit.channelservice.exception.ZaloBotApiException;
import iuh.fit.channelservice.inbound.ChatInboundPipeline;
import iuh.fit.channelservice.inbound.ZaloBotInboundAdapter;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.IntConsumer;

@Service
@RequiredArgsConstructor
@Slf4j
public class ZaloBotService {

    public static final String CONFIG_BOT_TOKEN = "botToken";
    public static final String CONFIG_WEBHOOK_SECRET = "webhookSecret";
    public static final String CONFIG_BOT_ID = "botId";
    public static final String CONFIG_BOT_NAME = "botName";
    public static final String CONFIG_ACCOUNT_TYPE = "accountType";
    public static final String CONFIG_WEBHOOK_REGISTERED_AT = "webhookRegisteredAt";
    public static final String CONFIG_LAST_INBOUND_ERROR = "lastInboundError";
    public static final String CONFIG_LAST_INBOUND_ERROR_AT = "lastInboundErrorAt";
    public static final String WEBHOOK_PATH = "/api/v1/public/zalo-bot/webhook/";
    public static final int MAX_TEXT_LENGTH = 2000;
    public static final long MAX_PHOTO_BYTES = 10L * 1024 * 1024;
    public static final long MAX_FILE_BYTES = 50L * 1024 * 1024;

    static final String RECEIVE_CLAIM_PREFIX = "receive:";
    private static final int CHAT_LOCK_STRIPES = 64;
    private static final int MAX_STORED_ERROR_LENGTH = 500;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Set<String> PHOTO_MIME_TYPES = Set.of("image/jpeg", "image/jpg", "image/png", "image/webp");
    private static final Set<String> FILE_EXTENSIONS = Set.of(
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "rtf", "txt", "csv",
            "zip", "rar", "7z", "gz",
            "png", "jpg", "jpeg", "gif", "webp",
            "mp3", "m4a", "aac", "wav", "mp4", "mov");
    private static final Map<String, String> EXTENSION_BY_MIME = Map.ofEntries(
            Map.entry("application/pdf", "pdf"),
            Map.entry("text/plain", "txt"),
            Map.entry("text/csv", "csv"),
            Map.entry("application/zip", "zip"),
            Map.entry("image/png", "png"),
            Map.entry("image/jpeg", "jpg"),
            Map.entry("image/gif", "gif"),
            Map.entry("image/webp", "webp"),
            Map.entry("audio/mpeg", "mp3"),
            Map.entry("audio/aac", "aac"),
            Map.entry("audio/wav", "wav"),
            Map.entry("video/mp4", "mp4"),
            Map.entry("video/quicktime", "mov"),
            Map.entry("application/msword", "doc"),
            Map.entry("application/vnd.openxmlformats-officedocument.wordprocessingml.document", "docx"),
            Map.entry("application/vnd.ms-excel", "xls"),
            Map.entry("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx"),
            Map.entry("application/vnd.ms-powerpoint", "ppt"),
            Map.entry("application/vnd.openxmlformats-officedocument.presentationml.presentation", "pptx"));

    private final TenantChannelRepository tenantChannelRepository;
    private final ZaloBotApiClient zaloBotApiClient;
    private final ChatInboundPipeline inboundPipeline;
    private final ZaloBotInboundAdapter inboundAdapter;
    private final TenantStatusGuard tenantStatusGuard;
    private final ChannelMediaStorage mediaStorage;
    private final ChannelDeliveryTracker deliveryTracker;
    private final ReentrantLock[] chatLocks = newLocks(CHAT_LOCK_STRIPES);

    @Value("${channel.webhook.public-base-url:${telegram.webhook.public-base-url:}}")
    private String webhookPublicBaseUrl;

    public TenantChannel assertWebhookSecret(String channelId, String secretTokenHeader) {
        TenantChannel channel = requireZaloBotChannel(channelId);
        String expectedSecret = configValue(channel, CONFIG_WEBHOOK_SECRET);
        if (expectedSecret == null || expectedSecret.isBlank()) {
            throw new InvalidWebhookSecretException("Kênh Zalo Bot " + channelId + " chưa có webhookSecret");
        }
        if (secretTokenHeader == null || !MessageDigest.isEqual(
                expectedSecret.getBytes(StandardCharsets.UTF_8), secretTokenHeader.getBytes(StandardCharsets.UTF_8))) {
            throw new InvalidWebhookSecretException("Secret token của webhook không khớp cho channelId=" + channelId);
        }
        return channel;
    }

    public String handleUpdate(TenantChannel channel, ZaloBotUpdate update) {
        String channelId = channel.getId();
        if (!channel.isActive()) {
            log.info("Bỏ qua tin Zalo Bot vì kênh đang tạm dừng, channelId={}", channelId);
            return null;
        }
        if (!tenantStatusGuard.isTenantActive(channel.getTenantId())) {
            log.info("Bỏ qua tin Zalo Bot vì tenant không hoạt động, tenantId={} channelId={}",
                    channel.getTenantId(), channelId);
            return null;
        }
        ZaloBotMessage message = update != null ? update.getMessage() : null;
        if (message == null) {
            log.debug("Bỏ qua sự kiện Zalo Bot không kèm message, channelId={} event={}", channelId,
                    update != null ? update.getEventName() : null);
            return null;
        }
        if (message.getFrom() == null || message.getFrom().getId() == null || message.getFrom().getId().isBlank()) {
            log.debug("Bỏ qua sự kiện Zalo Bot không có người gửi, channelId={} event={}", channelId,
                    update.getEventName());
            return null;
        }
        if (Boolean.TRUE.equals(message.getFrom().getIsBot())) {
            return null;
        }
        if (message.getChat() != null && message.getChat().getChatType() != null
                && !"PRIVATE".equalsIgnoreCase(message.getChat().getChatType())) {
            log.info("Bỏ qua tin Zalo Bot từ chat '{}' (chưa hỗ trợ nhóm), channelId={}",
                    message.getChat().getChatType(), channelId);
            return null;
        }
        String claimKey = message.getMessageId() != null && !message.getMessageId().isBlank()
                ? RECEIVE_CLAIM_PREFIX + message.getMessageId() : null;
        if (claimKey != null && !deliveryTracker.claimInboundEvent(channelId, claimKey)) {
            return null;
        }
        ReentrantLock lock = chatLocks[Math.floorMod((channelId + ":" + message.getFrom().getId()).hashCode(),
                chatLocks.length)];
        lock.lock();
        try {
            return inboundPipeline.accept(inboundAdapter.toMessage(channel, update));
        } catch (RuntimeException ex) {
            if (claimKey != null) {
                deliveryTracker.releaseInboundEvent(channelId, claimKey);
            }
            throw ex;
        } finally {
            lock.unlock();
        }
    }

    public void recordInboundFailure(String channelId, String reason) {
        try {
            tenantChannelRepository.recordInboundError(channelId, abbreviate(reason), Instant.now().getEpochSecond());
        } catch (Exception ex) {
            log.warn("Không lưu được lỗi xử lý webhook Zalo Bot cho channelId={}: {}", channelId, ex.getMessage());
        }
    }

    public String sendOutboundText(TenantChannel channel, String chatId, String text, int alreadySentParts,
            IntConsumer onPartSent) {
        String botToken = requireBotToken(channel);
        List<String> parts = splitText(text);
        String firstMessageId = null;
        for (int i = Math.max(alreadySentParts, 0); i < parts.size(); i++) {
            ZaloBotSentMessage sent = zaloBotApiClient.sendMessage(botToken, chatId, parts.get(i));
            if (firstMessageId == null && sent != null) {
                firstMessageId = sent.getMessageId();
            }
            if (onPartSent != null) {
                onPartSent.accept(i + 1);
            }
        }
        log.info("Đã gửi tin nhắn ra Zalo Bot channelId={} chatId={}", channel.getId(), chatId);
        return firstMessageId;
    }

    public static boolean fitsCaption(String text, List<MessageAttachmentEvent> attachments) {
        return text != null && !text.isBlank() && text.length() <= MAX_TEXT_LENGTH
                && attachments != null && attachments.size() == 1;
    }

    public String sendOutboundAttachments(TenantChannel channel, String chatId,
            List<MessageAttachmentEvent> attachments, String caption, int alreadySentAttachments,
            IntConsumer onAttachmentSent) {
        if (attachments == null || attachments.isEmpty()) {
            return null;
        }
        String botToken = requireBotToken(channel);
        String firstMessageId = null;
        for (int i = Math.max(alreadySentAttachments, 0); i < attachments.size(); i++) {
            MessageAttachmentEvent attachment = attachments.get(i);
            if (attachment == null) {
                throw new MediaTransferException("Tệp đính kèm gửi ra Zalo bị thiếu", 400);
            }
            // Private v2 files are read by key through storage-service; legacy files keep their URL.
            MediaContent content = mediaStorage.fetchAttachment(channel.getTenantId(), attachment);
            String mimeType = attachment.getKnowledgeMediaRef() != null
                    ? ChannelMediaStorage.resolveContentType(content.contentType(), attachment.getMimeType())
                    : normalizedMimeType(attachment.getMimeType(), content.contentType());
            String fileName = fileNameFor(ChannelMediaStorage.outboundFileName(attachment, mimeType), mimeType);
            ZaloBotSentMessage sent = sendAttachment(botToken, chatId, content.bytes(), fileName, mimeType,
                    i == 0 ? caption : null);
            if (sent == null && attachment.getKnowledgeMediaRef() != null) {
                throw new ZaloBotApiException("Zalo did not confirm the Knowledge upload", (Integer) null);
            }
            if (firstMessageId == null && sent != null) {
                firstMessageId = sent.getMessageId();
            }
            if (onAttachmentSent != null) {
                onAttachmentSent.accept(i + 1);
            }
        }
        log.info("Đã gửi tệp đính kèm ra Zalo Bot channelId={} chatId={} count={}", channel.getId(), chatId,
                attachments.size());
        return firstMessageId;
    }

    private ZaloBotSentMessage sendAttachment(String botToken, String chatId, byte[] bytes, String fileName,
            String mimeType, String caption) {
        if (PHOTO_MIME_TYPES.contains(mimeType) && bytes.length <= MAX_PHOTO_BYTES) {
            return zaloBotApiClient.sendPhoto(botToken, chatId, bytes, fileName, mimeType, caption);
        }
        if (bytes.length > MAX_FILE_BYTES) {
            throw new MediaTransferException("Tệp " + fileName + " vượt quá 50MB, Zalo không nhận", 400);
        }
        if (!FILE_EXTENSIONS.contains(extensionOf(fileName))) {
            throw new MediaTransferException("Zalo không hỗ trợ gửi tệp định dạng này: " + fileName, 400);
        }
        return zaloBotApiClient.sendFile(botToken, chatId, bytes, fileName, mimeType, caption);
    }

    static String fileNameFor(String declared, String mimeType) {
        String name = declared != null && !declared.isBlank() ? declared.trim() : "file";
        if (!extensionOf(name).isEmpty()) {
            return name;
        }
        String extension = EXTENSION_BY_MIME.get(mimeType);
        return extension != null ? name + "." + extension : name;
    }

    public static boolean supportsAttachment(String fileName, String mimeType) {
        return FILE_EXTENSIONS.contains(extensionOf(fileNameFor(fileName, mimeType)));
    }

    static String extensionOf(String fileName) {
        if (fileName == null) {
            return "";
        }
        int dot = fileName.lastIndexOf('.');
        return dot >= 0 && dot < fileName.length() - 1 ? fileName.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
    }

    static String normalizedMimeType(String declared, String downloaded) {
        String candidate = declared != null && !declared.isBlank() ? declared : downloaded;
        if (candidate == null || candidate.isBlank()) {
            return "application/octet-stream";
        }
        return candidate.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
    }

    static List<String> splitText(String text) {
        if (text == null || text.isEmpty()) {
            return List.of("");
        }
        if (text.length() <= MAX_TEXT_LENGTH) {
            return List.of(text);
        }
        List<String> parts = new ArrayList<>();
        String remaining = text;
        while (remaining.length() > MAX_TEXT_LENGTH) {
            String window = remaining.substring(0, MAX_TEXT_LENGTH);
            int cut = window.lastIndexOf('\n');
            if (cut <= 0) {
                cut = window.lastIndexOf(' ');
            }
            if (cut <= 0) {
                cut = MAX_TEXT_LENGTH;
            }
            if (Character.isHighSurrogate(remaining.charAt(cut - 1))) {
                cut--;
            }
            parts.add(remaining.substring(0, cut));
            remaining = remaining.substring(cut).stripLeading();
        }
        if (!remaining.isEmpty()) {
            parts.add(remaining);
        }
        return parts;
    }

    public ZaloBotWebhookVerification registerWebhook(TenantChannel channel) {
        String botToken = requireBotToken(channel);
        if (!hasPublicBaseUrl()) {
            throw new IllegalStateException("Chưa cấu hình channel.webhook.public-base-url (CHANNEL_WEBHOOK_PUBLIC_URL)"
                    + " - Zalo cần một URL HTTPS công khai để gửi tin nhắn về.");
        }
        ZaloBotInfo bot = zaloBotApiClient.getMe(botToken);

        Map<String, Object> config = channel.getConfig() != null ? new HashMap<>(channel.getConfig())
                : new HashMap<>();
        String secret = configValue(channel, CONFIG_WEBHOOK_SECRET);
        if (secret == null || secret.isBlank()) {
            secret = generateWebhookSecret();
        }
        ZaloBotWebhookInfo result = zaloBotApiClient.setWebhook(botToken, buildWebhookUrl(channel.getId()), secret);

        if (bot != null) {
            putIfPresent(config, CONFIG_BOT_ID, bot.getId());
            putIfPresent(config, CONFIG_BOT_NAME, bot.getDisplayName());
            putIfPresent(config, CONFIG_ACCOUNT_TYPE, bot.getAccountType());
        }
        config.put(CONFIG_WEBHOOK_SECRET, secret);
        config.put(CONFIG_WEBHOOK_REGISTERED_AT, Instant.now().getEpochSecond());
        config.remove(CONFIG_LAST_INBOUND_ERROR);
        config.remove(CONFIG_LAST_INBOUND_ERROR_AT);
        channel.setConfig(config);

        ZaloBotWebhookVerification verification = result != null ? result.getVerification() : null;
        log.info("Đã đăng ký webhook Zalo Bot cho channelId={} bot={} verification={}", channel.getId(),
                bot != null ? bot.getDisplayName() : "?", verification != null ? verification.getOutcome() : null);
        return verification;
    }

    public ZaloBotConnectionResponse reconnect(TenantChannel channel) {
        if (!channel.isActive()) {
            throw new IllegalStateException("Kênh Zalo Bot đang tạm dừng - bật lại kênh trước khi kết nối lại.");
        }
        ZaloBotWebhookVerification verification = registerWebhook(channel);
        ZaloBotConnectionResponse response = describeConnection(channel);
        response.setVerificationOk(verification != null ? verification.isOk() : null);
        response.setVerificationOutcome(verification != null ? verification.getOutcome() : null);
        response.setVerificationHint(verification != null ? verification.getHint() : null);
        return response;
    }

    public ZaloBotConnectionResponse describeConnection(TenantChannel channel) {
        ZaloBotWebhookInfo info = zaloBotApiClient.getWebhookInfo(requireBotToken(channel));
        String expectedUrl = expectedWebhookUrl(channel);
        String currentUrl = info != null ? info.getUrl() : null;
        boolean connected = expectedUrl != null && expectedUrl.equals(currentUrl);
        String inboundError = configValue(channel, CONFIG_LAST_INBOUND_ERROR);
        return ZaloBotConnectionResponse.builder()
                .channelId(channel.getId())
                .botName(configValue(channel, CONFIG_BOT_NAME))
                .botId(configValue(channel, CONFIG_BOT_ID))
                .accountType(configValue(channel, CONFIG_ACCOUNT_TYPE))
                .connected(connected)
                .webhookUrl(currentUrl == null || currentUrl.isBlank() ? null : currentUrl)
                .expectedWebhookUrl(expectedUrl)
                .lastInboundErrorMessage(inboundError)
                .lastInboundErrorAt(configLong(channel, CONFIG_LAST_INBOUND_ERROR_AT))
                .message(describeState(connected, expectedUrl, currentUrl, inboundError))
                .build();
    }

    private static String describeState(boolean connected, String expectedUrl, String currentUrl,
            String inboundError) {
        if (!connected) {
            if (expectedUrl == null) {
                return "Chưa cấu hình CHANNEL_WEBHOOK_PUBLIC_URL nên không xác định được webhook mong đợi.";
            }
            if (currentUrl == null || currentUrl.isBlank()) {
                return "Bot chưa gắn webhook. Bấm kết nối lại để đăng ký.";
            }
            return "Webhook đang trỏ sang địa chỉ khác (" + currentUrl + "). Bấm kết nối lại để trỏ về hệ thống.";
        }
        if (inboundError != null && !inboundError.isBlank()) {
            return "Zalo gọi được webhook nhưng hệ thống xử lý tin nhắn thất bại - tin của khách chưa vào Inbox.";
        }
        return "Webhook đang hoạt động.";
    }

    public boolean isConfigured(TenantChannel channel) {
        String botToken = configValue(channel, CONFIG_BOT_TOKEN);
        return botToken != null && !botToken.isBlank();
    }

    public boolean unregisterWebhook(TenantChannel channel) {
        return unregisterWebhookByToken(configValue(channel, CONFIG_BOT_TOKEN), channel.getId());
    }

    public boolean unregisterWebhookByToken(String botToken, String channelId) {
        if (botToken == null || botToken.isBlank()) {
            return true;
        }
        try {
            zaloBotApiClient.deleteWebhook(botToken);
            log.info("Đã gỡ webhook Zalo Bot cho channelId={}", channelId);
            return true;
        } catch (ZaloBotApiException ex) {
            log.warn("Không gỡ được webhook Zalo Bot cho channelId={}: {}", channelId, ex.getMessage());
            return false;
        }
    }

    public String expectedWebhookUrl(TenantChannel channel) {
        return hasPublicBaseUrl() ? buildWebhookUrl(channel.getId()) : null;
    }

    public String botTokenOf(TenantChannel channel) {
        return configValue(channel, CONFIG_BOT_TOKEN);
    }

    public TenantChannel requireZaloBotChannel(String channelId) {
        TenantChannel channel = tenantChannelRepository.findById(channelId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy kênh Zalo Bot: " + channelId));
        if (channel.getChannelType() != ChannelType.ZALO_BOT) {
            throw new IllegalArgumentException("Kênh " + channelId + " không phải kênh Zalo Bot");
        }
        return channel;
    }

    private boolean hasPublicBaseUrl() {
        return webhookPublicBaseUrl != null && !webhookPublicBaseUrl.isBlank();
    }

    private String buildWebhookUrl(String channelId) {
        String base = webhookPublicBaseUrl.endsWith("/")
                ? webhookPublicBaseUrl.substring(0, webhookPublicBaseUrl.length() - 1)
                : webhookPublicBaseUrl;
        return base + WEBHOOK_PATH + channelId;
    }

    public void ensureWebhookSecret(TenantChannel channel) {
        String secret = configValue(channel, CONFIG_WEBHOOK_SECRET);
        if (secret != null && !secret.isBlank()) {
            return;
        }
        Map<String, Object> config = channel.getConfig() != null ? new HashMap<>(channel.getConfig())
                : new HashMap<>();
        config.put(CONFIG_WEBHOOK_SECRET, generateWebhookSecret());
        channel.setConfig(config);
    }

    private static ReentrantLock[] newLocks(int count) {
        ReentrantLock[] locks = new ReentrantLock[count];
        for (int i = 0; i < count; i++) {
            locks[i] = new ReentrantLock();
        }
        return locks;
    }

    private static String generateWebhookSecret() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String requireBotToken(TenantChannel channel) {
        String botToken = configValue(channel, CONFIG_BOT_TOKEN);
        if (botToken == null || botToken.isBlank()) {
            throw new IllegalArgumentException("Kênh Zalo Bot " + channel.getId() + " chưa được cấu hình botToken");
        }
        return botToken;
    }

    private static void putIfPresent(Map<String, Object> config, String key, String value) {
        if (value != null && !value.isBlank()) {
            config.put(key, value);
        }
    }

    private static String abbreviate(String reason) {
        if (reason == null || reason.isBlank()) {
            return "Không rõ nguyên nhân";
        }
        return reason.length() <= MAX_STORED_ERROR_LENGTH ? reason
                : reason.substring(0, MAX_STORED_ERROR_LENGTH) + "...";
    }

    private static String configValue(TenantChannel channel, String key) {
        Map<String, Object> config = channel.getConfig();
        Object value = config != null ? config.get(key) : null;
        return value != null ? String.valueOf(value) : null;
    }

    private static Long configLong(TenantChannel channel, String key) {
        Map<String, Object> config = channel.getConfig();
        Object value = config != null ? config.get(key) : null;
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
