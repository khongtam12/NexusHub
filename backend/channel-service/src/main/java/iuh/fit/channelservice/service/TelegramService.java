package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.ContactClient;
import iuh.fit.channelservice.client.ConversationClient;
import iuh.fit.channelservice.client.MessageClient;
import iuh.fit.channelservice.client.TelegramApiClient;
import iuh.fit.channelservice.dto.request.CreateGuestContactRequest;
import iuh.fit.channelservice.dto.request.SaveMessageRequest;
import iuh.fit.channelservice.dto.response.TelegramConnectionResponse;
import iuh.fit.channelservice.dto.telegram.TelegramMessage;
import iuh.fit.channelservice.dto.telegram.TelegramUpdate;
import iuh.fit.channelservice.dto.telegram.TelegramUser;
import iuh.fit.channelservice.dto.telegram.TelegramWebhookInfo;
import iuh.fit.channelservice.exception.InvalidWebhookSecretException;
import iuh.fit.channelservice.exception.TelegramApiException;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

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
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final TenantChannelRepository tenantChannelRepository;
    private final TelegramApiClient telegramApiClient;
    private final ContactClient contactClient;
    private final ConversationClient conversationClient;
    private final MessageClient messageClient;

    @Value("${telegram.webhook.public-base-url:}")
    private String webhookPublicBaseUrl;

    // ---------------------------------------------------------------- inbound

    /**
     * Xử lý một update Telegram đẩy về. Trả về id message đã lưu, hoặc null nếu
     * update không phải loại cần xử lý (ví dụ update không kèm message).
     */
    public String handleUpdate(String channelId, TelegramUpdate update, String secretTokenHeader) {
        TenantChannel channel = requireTelegramChannel(channelId);

        String expectedSecret = configValue(channel, CONFIG_WEBHOOK_SECRET);
        if (expectedSecret != null && !expectedSecret.equals(secretTokenHeader)) {
            throw new InvalidWebhookSecretException(
                    "Secret token của webhook không khớp cho channelId=" + channelId);
        }

        if (!channel.isActive()) {
            throw new IllegalStateException("Kênh Telegram đang tạm ngưng hoạt động.");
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

        SaveMessageRequest msgReq = SaveMessageRequest.builder()
                .conversationId(conversationId)
                .tenantId(channel.getTenantId())
                .senderId(contactId)
                .senderName(guestName)
                .senderType("CUSTOMER")
                .direction("INBOUND")
                .messageType("TEXT")
                .content(resolveContent(message))
                .build();
        Map<String, Object> saved = messageClient.saveMessage(msgReq);

        String messageId = saved != null && saved.get("id") != null ? String.valueOf(saved.get("id")) : null;
        log.info("Đã lưu tin nhắn Telegram channelId={} conversationId={} messageId={}",
                channelId, conversationId, messageId);
        clearInboundFailure(channel);
        return messageId;
    }

    /**
     * Ghi lại lý do một update Telegram xử lý hụt.
     *
     * Webhook luôn trả 200 cho Telegram (xem {@code TelegramWebhookController}) để
     * Telegram không tự vô hiệu hoá kênh. Hệ quả là Telegram không ghi nhận lỗi nào,
     * nên nếu không lưu ở đây thì sự cố pipeline - contact-service chết,
     * message-service từ chối... - sẽ mất không dấu vết trong khi UI vẫn báo kênh
     * khoẻ và tin nhắn của khách thì bốc hơi.
     */
    public void recordInboundFailure(String channelId, String reason) {
        try {
            TenantChannel channel = requireTelegramChannel(channelId);
            Map<String, Object> config = channel.getConfig() != null
                    ? new HashMap<>(channel.getConfig())
                    : new HashMap<>();
            config.put(CONFIG_LAST_INBOUND_ERROR, abbreviate(reason));
            config.put(CONFIG_LAST_INBOUND_ERROR_AT, Instant.now().getEpochSecond());
            channel.setConfig(config);
            tenantChannelRepository.save(channel);
        } catch (Exception ex) {
            // Không để việc ghi log lỗi lại làm hỏng thêm luồng webhook.
            log.warn("Không lưu được lỗi xử lý webhook cho channelId={}: {}", channelId, ex.getMessage());
        }
    }

    /** Xoá dấu vết lỗi cũ khi một tin nhắn đã đi hết pipeline, chỉ ghi DB khi thực sự có gì để xoá. */
    private void clearInboundFailure(TenantChannel channel) {
        Map<String, Object> config = channel.getConfig();
        if (config == null
                || (!config.containsKey(CONFIG_LAST_INBOUND_ERROR)
                        && !config.containsKey(CONFIG_LAST_INBOUND_ERROR_AT))) {
            return;
        }
        Map<String, Object> updated = new HashMap<>(config);
        updated.remove(CONFIG_LAST_INBOUND_ERROR);
        updated.remove(CONFIG_LAST_INBOUND_ERROR_AT);
        channel.setConfig(updated);
        tenantChannelRepository.save(channel);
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

    // --------------------------------------------------------------- outbound

    /** Gửi text ra Telegram bằng token của đúng kênh đó. */
    public void sendOutboundText(TenantChannel channel, String chatId, String text) {
        String botToken = requireBotToken(channel);
        telegramApiClient.sendMessage(botToken, chatId, text);
        log.info("Đã gửi tin nhắn ra Telegram channelId={} chatId={}", channel.getId(), chatId);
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

        telegramApiClient.setWebhook(botToken, buildWebhookUrl(channel.getId()), secret);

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
                .message(describeState(connected, expectedUrl, currentUrl, inboundError))
                .build();
    }

    private String describeState(boolean connected, String expectedUrl, String currentUrl, String inboundError) {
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

    /** Gỡ webhook. Không ném lỗi vì thường được gọi lúc xoá/tắt kênh. */
    public void unregisterWebhook(TenantChannel channel) {
        String botToken = configValue(channel, CONFIG_BOT_TOKEN);
        if (botToken == null || botToken.isBlank()) {
            return;
        }
        try {
            telegramApiClient.deleteWebhook(botToken);
            log.info("Đã gỡ webhook Telegram cho channelId={}", channel.getId());
        } catch (TelegramApiException ex) {
            log.warn("Không gỡ được webhook Telegram cho channelId={}: {}", channel.getId(), ex.getMessage());
        }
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
