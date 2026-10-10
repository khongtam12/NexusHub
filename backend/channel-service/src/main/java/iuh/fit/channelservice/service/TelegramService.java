package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.ContactClient;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.client.TelegramApiClient;
import iuh.fit.channelservice.dto.request.CreateGuestContactRequest;
import iuh.fit.channelservice.dto.request.SaveMessageRequest;
import iuh.fit.channelservice.dto.response.TelegramConnectionResponse;
import iuh.fit.channelservice.dto.telegram.TelegramChat;
import iuh.fit.channelservice.dto.telegram.TelegramMessage;
import iuh.fit.channelservice.dto.telegram.TelegramUpdate;
import iuh.fit.channelservice.dto.telegram.TelegramUser;
import iuh.fit.channelservice.dto.telegram.TelegramWebhookInfo;
import iuh.fit.channelservice.exception.InvalidWebhookSecretException;
import iuh.fit.channelservice.exception.TelegramApiException;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.ChannelConversationBindingRepository;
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

    private static final String UNSUPPORTED_CONTENT_PLACEHOLDER = "[Loại tin nhắn chưa hỗ trợ]";
    private static final String DEFAULT_GUEST_NAME = "Khách vãng lai";
    private static final int MAX_STORED_ERROR_LENGTH = 500;
    private static final int MAX_TELEGRAM_TEXT_LENGTH = 4096;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Pattern BARE_START_COMMAND = Pattern.compile("^/start(@\\w+)?$");

    private final TenantChannelRepository tenantChannelRepository;
    private final TelegramApiClient telegramApiClient;
    private final ContactClient contactClient;
    private final ConversationClient conversationClient;
    private final MessageClient messageClient;
    private final InboundMessageOutboxService inboundMessageOutboxService;
    private final InboundOutboxFeatureFlags inboundOutboxFeatureFlags;
    private final ChannelDeliveryTracker deliveryTracker;
    private final ChannelConversationBindingRepository bindingRepository;
    private final TenantStatusGuard tenantStatusGuard;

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

        String updateId = update.getUpdateId() != null ? String.valueOf(update.getUpdateId()) : null;
        // With the outbox enabled, its unique key is the durable deduplication boundary.
        // Do not create a separate claim that could remain stuck if a later DB write fails.
        boolean outboxEnabled = inboundOutboxFeatureFlags.isTelegramEnabled();
        if (!outboxEnabled && !deliveryTracker.claimInboundEvent(channelId, updateId)) {
            return null;
        }

        try {
            return persistInboundMessage(channel, channelId, sender, message);
        } catch (RuntimeException ex) {
            if (!outboxEnabled) {
                deliveryTracker.releaseInboundEvent(channelId, updateId);
            }
            throw ex;
        }
    }

    private String persistInboundMessage(TenantChannel channel, String channelId,
            TelegramUser sender, TelegramMessage message) {
        String guestId = String.valueOf(sender.getId());
        String guestName = resolveSenderName(sender);

        CreateGuestContactRequest contactReq = CreateGuestContactRequest.builder()
                .tenantId(channel.getTenantId())
                .guestId(guestId)
                .name(guestName)
                .channelType(ChannelType.TELEGRAM.name())
                .build();
        String contactId = contactClient.getOrCreateGuestContact(contactReq);

        String conversationId = conversationClient.getOrCreateActiveConversation(
                contactId,
                ChannelType.TELEGRAM.name(),
                channel.getTenantId(),
                channel.getId());

        bindingRepository.upsert(conversationId, channel.getId(), chatIdOf(message, guestId), guestId);

        SaveMessageRequest msgReq = SaveMessageRequest.builder()
                .conversationId(conversationId)
                .tenantId(channel.getTenantId())
                .senderId(contactId)
                .senderName(guestName)
                .senderType("CUSTOMER")
                .direction("INBOUND")
                .messageType("TEXT")
                .content(resolveContent(message))
                .channelMessageId("telegram:" + channelId + ":" + message.getMessageId())
                .build();
        String externalEventId = "telegram:" + channelId + ":" + message.getMessageId();
        boolean queued;
        String resultMessageId;
        if (inboundOutboxFeatureFlags.isTelegramEnabled()) {
            queued = inboundMessageOutboxService.enqueue("TELEGRAM", channelId, externalEventId, msgReq);
            resultMessageId = queued ? externalEventId : null;
        } else {
            Map<String, Object> saved = messageClient.saveMessage(msgReq);
            queued = true;
            resultMessageId = saved != null && saved.get("id") != null ? String.valueOf(saved.get("id")) : null;
        }
        log.info("Queued Telegram inbound message channelId={} conversationId={} queued={}",
                channelId, conversationId, queued);
        clearInboundFailure(channel);
        return resultMessageId;
    }

    public void recordInboundFailure(String channelId, String reason) {
        try {
            tenantChannelRepository.recordInboundError(channelId, abbreviate(reason), Instant.now().getEpochSecond());
        } catch (Exception ex) {
            // Không để việc ghi log lỗi lại làm hỏng thêm luồng webhook.
            log.warn("Không lưu được lỗi xử lý webhook cho channelId={}: {}", channelId, ex.getMessage());
        }
    }

    private void clearInboundFailure(TenantChannel channel) {
        Map<String, Object> config = channel.getConfig();
        if (config == null
                || (!config.containsKey(CONFIG_LAST_INBOUND_ERROR)
                        && !config.containsKey(CONFIG_LAST_INBOUND_ERROR_AT))) {
            return;
        }
        tenantChannelRepository.clearInboundError(channel.getId());
    }

    private String abbreviate(String reason) {
        if (reason == null || reason.isBlank()) {
            return "Không rõ nguyên nhân";
        }
        return reason.length() <= MAX_STORED_ERROR_LENGTH
                ? reason
                : reason.substring(0, MAX_STORED_ERROR_LENGTH) + "...";
    }

    /**
     * Telegram không gửi text cho ảnh/sticker/voice. Lưu placeholder thay vì bỏ qua
     * để agent còn thấy là khách có nhắn gì đó (giới hạn đã biết của giai đoạn này).
     */
    private String resolveContent(TelegramMessage message) {
        if (message.getText() != null && !message.getText().isBlank()) {
            return message.getText();
        }
        if (message.getCaption() != null && !message.getCaption().isBlank()) {
            return message.getCaption();
        }
        return UNSUPPORTED_CONTENT_PLACEHOLDER;
    }

    private String resolveSenderName(TelegramUser sender) {
        StringBuilder name = new StringBuilder();
        if (sender.getFirstName() != null && !sender.getFirstName().isBlank()) {
            name.append(sender.getFirstName().trim());
        }
        if (sender.getLastName() != null && !sender.getLastName().isBlank()) {
            if (name.length() > 0) {
                name.append(' ');
            }
            name.append(sender.getLastName().trim());
        }
        if (name.length() > 0) {
            return name.toString();
        }
        if (sender.getUsername() != null && !sender.getUsername().isBlank()) {
            return sender.getUsername();
        }
        return DEFAULT_GUEST_NAME;
    }

    private boolean isBareStartCommand(String text) {
        return text != null && BARE_START_COMMAND.matcher(text.trim()).matches();
    }

    private String chatIdOf(TelegramMessage message, String fallbackUserId) {
        TelegramChat chat = message.getChat();
        return chat != null && chat.getId() != null ? String.valueOf(chat.getId()) : fallbackUserId;
    }

    // --------------------------------------------------------------- outbound

    public void sendOutboundText(TenantChannel channel, String chatId, String text,
            int alreadySentParts, IntConsumer onPartSent) {
        String botToken = requireBotToken(channel);
        List<String> parts = splitForTelegram(text);
        for (int i = Math.max(alreadySentParts, 0); i < parts.size(); i++) {
            telegramApiClient.sendMessage(botToken, chatId, parts.get(i));
            if (onPartSent != null && parts.size() > 1) {
                onPartSent.accept(i + 1);
            }
        }
        log.info("Đã gửi tin nhắn ra Telegram channelId={} chatId={}", channel.getId(), chatId);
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
        boolean settingsOutdated = connected && isMaxConnectionsOutdated(info.getMaxConnections());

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
                .message(describeState(connected, expectedUrl, currentUrl, inboundError, settingsOutdated))
                .build();
    }

    public boolean isMaxConnectionsOutdated(Integer currentMaxConnections) {
        return webhookMaxConnections >= 1 && currentMaxConnections != null
                && currentMaxConnections != webhookMaxConnections;
    }

    private String describeState(boolean connected, String expectedUrl, String currentUrl, String inboundError,
            boolean settingsOutdated) {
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
        if (settingsOutdated) {
            return "Webhook đang hoạt động nhưng còn dùng cấu hình cũ (nhận tin song song) - bấm Kết nối lại để áp dụng.";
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
