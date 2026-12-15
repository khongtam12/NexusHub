package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.TelegramApiClient;
import iuh.fit.channelservice.client.TelegramUploadMethod;
import iuh.fit.channelservice.dto.chat.MediaContent;
import iuh.fit.channelservice.dto.event.MessageAttachmentEvent;
import iuh.fit.channelservice.dto.response.TelegramConnectionResponse;
import iuh.fit.channelservice.dto.telegram.TelegramChat;
import iuh.fit.channelservice.dto.telegram.TelegramMessage;
import iuh.fit.channelservice.dto.telegram.TelegramMessageReactionUpdated;
import iuh.fit.channelservice.dto.telegram.TelegramUpdate;
import iuh.fit.channelservice.dto.telegram.TelegramUser;
import iuh.fit.channelservice.dto.telegram.TelegramWebhookInfo;
import iuh.fit.channelservice.exception.InvalidWebhookSecretException;
import iuh.fit.channelservice.exception.MediaTransferException;
import iuh.fit.channelservice.exception.TelegramApiException;
import iuh.fit.channelservice.inbound.ChatInboundPipeline;
import iuh.fit.channelservice.inbound.TelegramInboundAdapter;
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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntConsumer;
import java.util.regex.Pattern;

/**
 * Tích hợp kênh Telegram: nhận update từ webhook đưa vào pipeline
 * contact -> conversation -> message (giống {@link WidgetPublicService}), và gửi
 * tin trả lời của agent ngược ra Telegram.
 *
 * Mỗi bot là một {@link TenantChannel} riêng, token nằm trong config của chính
 * dòng đó, nên một tenant có thể chạy nhiều bot song song.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TelegramService {

    public static final String CONFIG_BOT_TOKEN = "botToken";
    public static final String CONFIG_BOT_USERNAME = "botUsername";
    public static final String CONFIG_WEBHOOK_SECRET = "webhookSecret";
    /** Unix time (giây) của lần đăng ký webhook gần nhất - mốc để biết lỗi Telegram còn mới hay không. */
    public static final String CONFIG_WEBHOOK_REGISTERED_AT = "webhookRegisteredAt";
    public static final String CONFIG_LAST_INBOUND_ERROR = "lastInboundError";
    public static final String CONFIG_LAST_INBOUND_ERROR_AT = "lastInboundErrorAt";

    private static final int MAX_STORED_ERROR_LENGTH = 500;
    private static final int MAX_TELEGRAM_TEXT_LENGTH = 4096;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Pattern BARE_START_COMMAND = Pattern.compile("^/start(@\\w+)?$");

    private final TenantChannelRepository tenantChannelRepository;
    private final TelegramApiClient telegramApiClient;
    private final ChatInboundPipeline inboundPipeline;
    private final TelegramInboundAdapter inboundAdapter;
    private final TenantStatusGuard tenantStatusGuard;
    private final ChannelMediaStorage mediaStorage;

    @Value("${telegram.webhook.public-base-url:}")
    private String webhookPublicBaseUrl;

    @Value("${telegram.webhook.max-connections:1}")
    private int webhookMaxConnections;

    // ---------------------------------------------------------------- inbound

    public TenantChannel assertWebhookSecret(String channelId, String secretTokenHeader) {
        TenantChannel channel = requireTelegramChannel(channelId);

        String expectedSecret = configValue(channel, CONFIG_WEBHOOK_SECRET);
        if (expectedSecret == null || expectedSecret.isBlank()) {
            throw new InvalidWebhookSecretException(
                    "Kênh Telegram " + channelId + " chưa có webhookSecret, từ chối update. "
                            + "Đăng ký lại webhook cho kênh này trước khi nhận tin.");
        }
        if (secretTokenHeader == null || !MessageDigest.isEqual(
                expectedSecret.getBytes(StandardCharsets.UTF_8), secretTokenHeader.getBytes(StandardCharsets.UTF_8))) {
            throw new InvalidWebhookSecretException(
                    "Secret token của webhook không khớp cho channelId=" + channelId);
        }
        return channel;
    }

    public String handleUpdate(String channelId, TelegramUpdate update, String secretTokenHeader) {
        TenantChannel channel = assertWebhookSecret(channelId, secretTokenHeader);

        if (!channel.isActive()) {
            throw new IllegalStateException("Kênh Telegram đang tạm ngưng hoạt động.");
        }

        if (!tenantStatusGuard.isTenantActive(channel.getTenantId())) {
            log.info("Bỏ qua update Telegram vì tenant không hoạt động, tenantId={} channelId={}",
                    channel.getTenantId(), channelId);
            return null;
        }

        if (update != null && update.getMessageReaction() != null) {
            handleReaction(channel, channelId, update);
            return null;
        }

        if (update == null || update.getMessage() == null) {
            log.debug("Bỏ qua update Telegram không kèm message, channelId={}", channelId);
            return null;
        }

        TelegramMessage message = update.getMessage();
        TelegramUser sender = message.getFrom();
        if (sender == null || sender.getId() == null) {
            log.warn("Update Telegram không xác định được người gửi, channelId={}", channelId);
            return null;
        }

        TelegramChat chat = message.getChat();
        if (chat != null && chat.getType() != null && !"private".equalsIgnoreCase(chat.getType())) {
            log.warn("Bỏ qua tin nhắn Telegram từ chat '{}' (chưa hỗ trợ hội thoại nhóm), channelId={} chatId={}",
                    chat.getType(), channelId, chat.getId());
            return null;
        }

        if (isBareStartCommand(message.getText())) {
            log.debug("Bỏ qua lệnh /start không kèm tham số, channelId={}", channelId);
            return null;
        }

        return inboundPipeline.accept(inboundAdapter.toMessage(channel, update));
    }

    private void handleReaction(TenantChannel channel, String channelId, TelegramUpdate update) {
        TelegramMessageReactionUpdated reaction = update.getMessageReaction();
        if (reaction.getUser() == null || reaction.getUser().getId() == null) {
            log.debug("Bỏ qua cảm xúc Telegram không rõ người thả, channelId={}", channelId);
            return;
        }
        TelegramChat chat = reaction.getChat();
        if (chat != null && chat.getType() != null && !"private".equalsIgnoreCase(chat.getType())) {
            log.debug("Bỏ qua cảm xúc Telegram từ chat '{}', channelId={}", chat.getType(), channelId);
            return;
        }
        inboundPipeline.accept(inboundAdapter.toReaction(channel, update));
    }

    public void recordInboundFailure(String channelId, String reason) {
        try {
            tenantChannelRepository.recordInboundError(channelId, abbreviate(reason), Instant.now().getEpochSecond());
        } catch (Exception ex) {
            // Không để việc ghi log lỗi lại làm hỏng thêm luồng webhook.
            log.warn("Không lưu được lỗi xử lý webhook cho channelId={}: {}", channelId, ex.getMessage());
        }
    }

    private String abbreviate(String reason) {
        if (reason == null || reason.isBlank()) {
            return "Không rõ nguyên nhân";
        }
        return reason.length() <= MAX_STORED_ERROR_LENGTH
                ? reason
                : reason.substring(0, MAX_STORED_ERROR_LENGTH) + "...";
    }

    private boolean isBareStartCommand(String text) {
        return text != null && BARE_START_COMMAND.matcher(text.trim()).matches();
    }

    // --------------------------------------------------------------- outbound

    public String sendOutboundText(TenantChannel channel, String chatId, String text,
            int alreadySentParts, IntConsumer onPartSent, Long replyToMessageId) {
        String botToken = requireBotToken(channel);
        List<String> parts = splitForTelegram(text);
        String firstPlatformRef = null;
        for (int i = Math.max(alreadySentParts, 0); i < parts.size(); i++) {
            Long effectiveReplyTo = i == 0 ? replyToMessageId : null;
            TelegramMessage sent = telegramApiClient.sendMessage(botToken, chatId, parts.get(i), effectiveReplyTo);
            if (firstPlatformRef == null && sent != null) {
                firstPlatformRef = TelegramInboundAdapter.platformRef(chatId, sent.getMessageId());
            }
            if (onPartSent != null) {
                onPartSent.accept(i + 1);
            }
        }
        log.info("Đã gửi tin nhắn ra Telegram channelId={} chatId={}", channel.getId(), chatId);
        return firstPlatformRef;
    }

    public String sendOutboundAttachments(TenantChannel channel, String chatId,
            List<MessageAttachmentEvent> attachments, int alreadySentAttachments, IntConsumer onAttachmentSent) {
        if (attachments == null || attachments.isEmpty()) {
            return null;
        }
        String botToken = requireBotToken(channel);
        String firstPlatformRef = null;
        for (int i = Math.max(alreadySentAttachments, 0); i < attachments.size(); i++) {
            MessageAttachmentEvent attachment = attachments.get(i);
            if (attachment == null) {
                throw new MediaTransferException("Tệp đính kèm gửi ra Telegram bị thiếu", 400);
            }
            // Private v2 files are read by key through storage-service; legacy files keep their URL.
            MediaContent content = mediaStorage.fetchAttachment(channel.getTenantId(), attachment);
            String mimeType = attachment.getKnowledgeMediaRef() != null
                    ? ChannelMediaStorage.resolveContentType(content.contentType(), attachment.getMimeType())
                    : normalizedMimeType(attachment.getMimeType(), content.contentType());
            String fileName = ChannelMediaStorage.outboundFileName(attachment, mimeType);
            TelegramMessage sent = sendAttachment(botToken, chatId, content.bytes(), fileName, mimeType);
            if (sent == null && attachment.getKnowledgeMediaRef() != null) {
                throw new TelegramApiException("Telegram did not confirm the Knowledge upload", (Integer) null);
            }
            if (firstPlatformRef == null && sent != null) {
                firstPlatformRef = TelegramInboundAdapter.platformRef(chatId, sent.getMessageId());
            }
            if (onAttachmentSent != null) {
                onAttachmentSent.accept(i + 1);
            }
        }
        log.info("Đã gửi tệp đính kèm ra Telegram channelId={} chatId={} count={}",
                channel.getId(), chatId, attachments.size());
        return firstPlatformRef;
    }

    private TelegramMessage sendAttachment(String botToken, String chatId, byte[] bytes, String fileName,
            String mimeType) {
        TelegramUploadMethod method = TelegramUploadMethod.of(mimeType, bytes.length);
        try {
            return telegramApiClient.sendMedia(botToken, method.method(), method.field(), chatId, bytes, fileName,
                    mimeType);
        } catch (TelegramApiException ex) {
            if (method != TelegramUploadMethod.PHOTO || !Integer.valueOf(400).equals(ex.getErrorCode())) {
                throw ex;
            }
            log.warn("Telegram từ chối gửi ảnh dạng photo, gửi lại dạng document: {}", ex.getMessage());
            return telegramApiClient.sendMedia(botToken, TelegramUploadMethod.DOCUMENT.method(),
                    TelegramUploadMethod.DOCUMENT.field(), chatId, bytes, fileName, mimeType);
        }
    }

    public void sendOutboundReaction(TenantChannel channel, String chatId, Long messageId, String emojiOrNull) {
        telegramApiClient.setMessageReaction(requireBotToken(channel), chatId, messageId, emojiOrNull);
        log.info("Đã đồng bộ cảm xúc ra Telegram channelId={} chatId={} messageId={} emoji={}",
                channel.getId(), chatId, messageId, emojiOrNull);
    }

    static String normalizedMimeType(String declared, String downloaded) {
        String candidate = declared != null && !declared.isBlank() ? declared : downloaded;
        if (candidate == null || candidate.isBlank()) {
            return "application/octet-stream";
        }
        return candidate.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
    }

    static List<String> splitForTelegram(String text) {
        if (text == null || text.isEmpty()) {
            return List.of("");
        }
        if (text.length() <= MAX_TELEGRAM_TEXT_LENGTH) {
            return List.of(text);
        }

        List<String> parts = new ArrayList<>();
        String remaining = text;
        while (remaining.length() > MAX_TELEGRAM_TEXT_LENGTH) {
            String window = remaining.substring(0, MAX_TELEGRAM_TEXT_LENGTH);
            int cut = window.lastIndexOf('\n');
            if (cut <= 0) {
                cut = window.lastIndexOf(' ');
            }
            if (cut <= 0) {
                cut = MAX_TELEGRAM_TEXT_LENGTH;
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

    // ---------------------------------------------------------------- webhook

    /**
     * Xác thực token rồi đăng ký webhook cho kênh. Ghi {@code botUsername} và
     * {@code webhookSecret} vào config của kênh (caller chịu trách nhiệm lưu lại).
     */
    public void registerWebhook(TenantChannel channel) {
        String botToken = requireBotToken(channel);

        if (webhookPublicBaseUrl == null || webhookPublicBaseUrl.isBlank()) {
            throw new IllegalStateException(
                    "Chưa cấu hình telegram.webhook.public-base-url (TELEGRAM_WEBHOOK_PUBLIC_URL) "
                            + "- Telegram cần một URL HTTPS công khai để gửi tin nhắn về.");
        }

        TelegramUser bot = telegramApiClient.getMe(botToken);

        Map<String, Object> config = channel.getConfig() != null
                ? new HashMap<>(channel.getConfig())
                : new HashMap<>();

        String secret = configValue(channel, CONFIG_WEBHOOK_SECRET);
        if (secret == null || secret.isBlank()) {
            secret = generateWebhookSecret();
        }

        // Telegram giữ nguyên last_error_message cho tới khi webhook bị gỡ: gọi
        // setWebhook đè lên cùng một URL không xoá trạng thái lỗi, nên một sự cố đã
        // khắc phục xong (tunnel chết, service chết) vẫn hiện mãi trên UI và nút
        // "Kết nối lại" trông như không có tác dụng. Gỡ trước rồi đăng ký lại để
        // Telegram reset thật. deleteWebhook không kèm drop_pending_updates nên các
        // update đang xếp hàng vẫn được giữ.
        try {
            telegramApiClient.deleteWebhook(botToken);
        } catch (TelegramApiException ex) {
            log.warn("Không gỡ được webhook cũ trước khi đăng ký lại channelId={}: {}",
                    channel.getId(), ex.getMessage());
        }

        telegramApiClient.setWebhook(botToken, buildWebhookUrl(channel.getId()), secret, webhookMaxConnections);

        if (bot != null && bot.getUsername() != null) {
            config.put(CONFIG_BOT_USERNAME, bot.getUsername());
        }
        config.put(CONFIG_WEBHOOK_SECRET, secret);
        config.put(CONFIG_WEBHOOK_REGISTERED_AT, Instant.now().getEpochSecond());
        // Đăng ký lại là một lần làm lại từ đầu: lỗi pipeline của lần trước không còn
        // mô tả đúng tình trạng hiện tại nữa.
        config.remove(CONFIG_LAST_INBOUND_ERROR);
        config.remove(CONFIG_LAST_INBOUND_ERROR_AT);
        channel.setConfig(config);

        log.info("Đã đăng ký webhook Telegram cho channelId={} bot=@{}", channel.getId(),
                bot != null ? bot.getUsername() : "?");
    }

    /**
     * Đăng ký lại webhook bất kể token có đổi hay không, rồi trả về trạng thái.
     *
     * Cần thiết vì URL webhook phụ thuộc vào {@code telegram.webhook.public-base-url}:
     * kênh tạo lúc biến này còn trống, hoặc URL tunnel đổi sau mỗi lần restart ở máy
     * dev, sẽ kẹt vĩnh viễn nếu chỉ đăng ký lại khi đổi token.
     */
    public TelegramConnectionResponse reconnect(TenantChannel channel) {
        // Kênh tạm dừng đã được unregisterWebhook lúc tắt (xem ChannelService) - đăng
        // ký lại ở đây sẽ âm thầm phá vỡ đúng ý nghĩa của việc tạm dừng: Telegram gọi
        // webhook trở lại trong khi handleUpdate() vẫn từ chối vì isActive=false, nên
        // tin nhắn khách vẫn mất, chỉ khác là mất kèm báo lỗi hệ thống gây hiểu nhầm
        // thay vì Telegram tự biết không có webhook để gọi.
        if (!channel.isActive()) {
            throw new IllegalStateException(
                    "Kênh Telegram đang tạm dừng - bật lại kênh trước khi kết nối lại webhook.");
        }
        registerWebhook(channel);
        return describeConnection(channel);
    }

    /** Hỏi Telegram xem webhook của bot đang trỏ đi đâu và có lỗi gì không. */
    public TelegramConnectionResponse describeConnection(TenantChannel channel) {
        String botToken = requireBotToken(channel);
        TelegramWebhookInfo info = telegramApiClient.getWebhookInfo(botToken);

        String expectedUrl = hasPublicBaseUrl() ? buildWebhookUrl(channel.getId()) : null;
        String currentUrl = info != null ? info.getUrl() : null;
        boolean connected = expectedUrl != null && expectedUrl.equals(currentUrl);
        String outdatedReason = !connected ? null
                : isMaxConnectionsOutdated(info.getMaxConnections()) ? "nhận tin song song"
                : isAllowedUpdatesOutdated(info.getAllowedUpdates()) ? "chưa nhận cảm xúc của khách"
                : null;

        // Telegram chỉ cập nhật last_error_* khi nó gọi hụt, và không bao giờ tự xoá
        // khi gọi lại thành công. Lỗi xảy ra trước lần đăng ký webhook gần nhất là
        // tàn dư của sự cố đã xử lý xong, không phải tình trạng hiện tại - không
        // đánh dấu thì UI báo động nhầm mãi mãi.
        Long lastErrorDate = info != null ? info.getLastErrorDate() : null;
        Long registeredAt = configLong(channel, CONFIG_WEBHOOK_REGISTERED_AT);
        boolean lastErrorStale = lastErrorDate != null && registeredAt != null && lastErrorDate < registeredAt;

        String inboundError = configValue(channel, CONFIG_LAST_INBOUND_ERROR);

        return TelegramConnectionResponse.builder()
                .channelId(channel.getId())
                .botUsername(configValue(channel, CONFIG_BOT_USERNAME))
                .connected(connected)
                .webhookUrl(currentUrl)
                .expectedWebhookUrl(expectedUrl)
                .pendingUpdateCount(info != null ? info.getPendingUpdateCount() : null)
                .lastErrorMessage(info != null ? info.getLastErrorMessage() : null)
                .lastErrorDate(lastErrorDate)
                .lastErrorStale(lastErrorStale)
                .lastInboundErrorMessage(inboundError)
                .lastInboundErrorAt(configLong(channel, CONFIG_LAST_INBOUND_ERROR_AT))
                .message(describeState(connected, expectedUrl, currentUrl, inboundError, outdatedReason))
                .build();
    }

    public boolean isAllowedUpdatesOutdated(List<String> currentAllowedUpdates) {
        return currentAllowedUpdates == null
                || !currentAllowedUpdates.containsAll(TelegramApiClient.ALLOWED_UPDATES);
    }

    public boolean isMaxConnectionsOutdated(Integer currentMaxConnections) {
        return webhookMaxConnections >= 1 && currentMaxConnections != null
                && currentMaxConnections != webhookMaxConnections;
    }

    private String describeState(boolean connected, String expectedUrl, String currentUrl, String inboundError,
            String outdatedReason) {
        if (!connected) {
            if (expectedUrl == null) {
                return "Chưa cấu hình TELEGRAM_WEBHOOK_PUBLIC_URL nên không xác định được webhook mong đợi.";
            }
            if (currentUrl == null || currentUrl.isBlank()) {
                return "Bot chưa gắn webhook. Bấm kết nối lại để đăng ký.";
            }
            return "Webhook đang trỏ sang địa chỉ khác (" + currentUrl + "). Bấm kết nối lại để trỏ về hệ thống.";
        }
        // Webhook trỏ đúng chỗ không có nghĩa tin nhắn vào được Inbox: pipeline phía
        // sau vẫn có thể gãy trong khi Telegram nhận đủ 200.
        if (inboundError != null && !inboundError.isBlank()) {
            return "Telegram gọi được webhook nhưng hệ thống xử lý tin nhắn thất bại - tin của khách chưa vào Inbox.";
        }
        if (outdatedReason != null) {
            return "Webhook đang hoạt động nhưng còn dùng cấu hình cũ (" + outdatedReason
                    + ") - bấm Kết nối lại để áp dụng.";
        }
        return "Webhook đang hoạt động.";
    }

    /** Kênh đã có token để thao tác với Bot API hay chưa. */
    public boolean isConfigured(TenantChannel channel) {
        String botToken = configValue(channel, CONFIG_BOT_TOKEN);
        return botToken != null && !botToken.isBlank();
    }

    private boolean hasPublicBaseUrl() {
        return webhookPublicBaseUrl != null && !webhookPublicBaseUrl.isBlank();
    }

    public boolean unregisterWebhook(TenantChannel channel) {
        return unregisterWebhookByToken(configValue(channel, CONFIG_BOT_TOKEN), channel.getId());
    }

    public boolean unregisterWebhookByToken(String botToken, String channelId) {
        if (botToken == null || botToken.isBlank()) {
            return true;
        }
        try {
            telegramApiClient.deleteWebhook(botToken);
            log.info("Đã gỡ webhook Telegram cho channelId={}", channelId);
            return true;
        } catch (TelegramApiException ex) {
            log.warn("Không gỡ được webhook Telegram cho channelId={}: {}", channelId, ex.getMessage());
            return false;
        }
    }

    public String expectedWebhookUrl(TenantChannel channel) {
        return hasPublicBaseUrl() ? buildWebhookUrl(channel.getId()) : null;
    }

    public String botTokenOf(TenantChannel channel) {
        return configValue(channel, CONFIG_BOT_TOKEN);
    }

    private String buildWebhookUrl(String channelId) {
        String base = webhookPublicBaseUrl.endsWith("/")
                ? webhookPublicBaseUrl.substring(0, webhookPublicBaseUrl.length() - 1)
                : webhookPublicBaseUrl;
        return base + "/api/v1/public/telegram/webhook/" + channelId;
    }

    private String generateWebhookSecret() {
        byte[] bytes = new byte[24];
        SECURE_RANDOM.nextBytes(bytes);
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    // ----------------------------------------------------------------- helper

    public TenantChannel requireTelegramChannel(String channelId) {
        TenantChannel channel = tenantChannelRepository.findById(channelId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy kênh Telegram: " + channelId));
        if (channel.getChannelType() != ChannelType.TELEGRAM) {
            throw new IllegalArgumentException("Kênh " + channelId + " không phải kênh Telegram");
        }
        return channel;
    }

    private String requireBotToken(TenantChannel channel) {
        String botToken = configValue(channel, CONFIG_BOT_TOKEN);
        if (botToken == null || botToken.isBlank()) {
            throw new IllegalArgumentException("Kênh Telegram " + channel.getId() + " chưa được cấu hình botToken");
        }
        return botToken;
    }

    private String configValue(TenantChannel channel, String key) {
        Map<String, Object> config = channel.getConfig();
        if (config == null) {
            return null;
        }
        Object value = config.get(key);
        return value != null ? String.valueOf(value) : null;
    }

    /**
     * Đọc mốc thời gian trong config. Giá trị đi qua JSONB nên có thể quay về dưới
     * dạng Integer, Long hay String tuỳ lần ghi - đọc qua Number/parse cho chắc.
     */
    private Long configLong(TenantChannel channel, String key) {
        Map<String, Object> config = channel.getConfig();
        if (config == null) {
            return null;
        }
        Object value = config.get(key);
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            log.warn("Giá trị {} trong config kênh {} không phải số: {}", key, channel.getId(), value);
            return null;
        }
    }
}
