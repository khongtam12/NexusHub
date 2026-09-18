package iuh.fit.channelservice.lifecycle;

import iuh.fit.channelservice.model.ChannelCleanupTask;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.ChannelCleanupTaskRepository;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.service.TelegramService;
import iuh.fit.channelservice.util.SecretCipher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;

/**
 * Vòng đời kênh Telegram: mỗi bot chỉ gắn một kênh (Telegram chỉ giữ một webhook cho mỗi
 * bot), webhook phải được đăng ký / gỡ theo trạng thái kênh, và webhook của bot cũ phải
 * được gỡ khi đổi bot hoặc xoá kênh.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TelegramChannelHandler implements ChannelLifecycleHandler {

    private static final String WEBHOOK_REGISTERED = "telegram.webhookRegistered";
    private static final String BOT_CHANGED = "telegram.botChanged";

    private final TenantChannelRepository tenantChannelRepository;
    private final TelegramService telegramService;
    private final SecretCipher secretCipher;
    private final ChannelCleanupTaskRepository cleanupTaskRepository;

    @Override
    public ChannelType type() {
        return ChannelType.TELEGRAM;
    }

    @Override
    public void validateAndNormalize(ChannelOperation op) {
        // Khi sửa kênh, token chỉ được kiểm tra nếu thực sự đổi (beforeUpdateSave).
        if (op.isCreate()) {
            assertBotTokenNotUsedElsewhere(configString(op.getConfig(), TelegramService.CONFIG_BOT_TOKEN), null);
        }
    }

    @Override
    public String identityFingerprint(Map<String, Object> config) {
        return secretCipher.fingerprint(configString(config, TelegramService.CONFIG_BOT_TOKEN));
    }

    @Override
    public IllegalArgumentException duplicateIdentityException() {
        return new IllegalArgumentException(
                "Bot token này đã được kết nối ở một kênh khác. "
                        + "Mỗi bot Telegram chỉ dùng được cho một kênh, "
                        + "vì Telegram chỉ giữ một webhook cho mỗi bot.");
    }

    // ------------------------------------------------------------------ tạo

    /** Token sai thì bước này ném lỗi và saga rollback, tránh để lại kênh chết trong DB. */
    @Override
    public void afterCreated(ChannelOperation op) {
        log.info("Saga Step 4: Registering Telegram webhook for channelId={}", op.getChannel().getId());
        telegramService.registerWebhook(op.getChannel());
        op.flag(WEBHOOK_REGISTERED);
        op.requestResave();
    }

    @Override
    public void compensateCreate(ChannelOperation op) {
        if (op.isFlagged(WEBHOOK_REGISTERED)) {
            telegramService.unregisterWebhook(op.getChannel());
        }
    }

    // ------------------------------------------------------------------ sửa

    @Override
    public void beforeUpdateSave(ChannelOperation op) {
        TenantChannel channel = op.getChannel();
        String previousBotToken = configString(op.getPreviousConfig(), TelegramService.CONFIG_BOT_TOKEN);
        String newBotToken = configString(channel.getConfig(), TelegramService.CONFIG_BOT_TOKEN);

        boolean botChanged = false;
        if (newBotToken != null && !newBotToken.isBlank() && !newBotToken.equals(previousBotToken)) {
            assertBotTokenNotUsedElsewhere(newBotToken, channel.getId());
            channel.getConfig().remove(TelegramService.CONFIG_WEBHOOK_SECRET);
            botChanged = true;
            op.flag(BOT_CHANGED);
        }

        if (botChanged || (op.activeChanged() && telegramService.isConfigured(channel))) {
            if (op.isNextActive()) {
                telegramService.registerWebhook(channel);
                op.flag(WEBHOOK_REGISTERED);
            } else if (!botChanged) {
                telegramService.unregisterWebhook(channel);
            }
        }
    }

    @Override
    public void onUpdateSaveFailed(ChannelOperation op) {
        if (op.isFlagged(WEBHOOK_REGISTERED)) {
            telegramService.unregisterWebhook(op.getChannel());
        }
    }

    /** Gỡ webhook bot cũ chỉ sau khi đã lưu bot mới, để lưu hỏng thì bot cũ vẫn chạy. */
    @Override
    public void afterUpdateSaved(ChannelOperation op) {
        if (op.isFlagged(BOT_CHANGED)) {
            retireBotWebhook(op.getChannel().getId(),
                    configString(op.getPreviousConfig(), TelegramService.CONFIG_BOT_TOKEN),
                    configString(op.getPreviousConfig(), TelegramService.CONFIG_BOT_USERNAME));
        }
    }

    // ------------------------------------------------------------ bật tắt, xoá

    /**
     * Tắt kênh mà vẫn để webhook thì Telegram cứ gửi tin về rồi bị từ chối: tin nhắn của
     * khách mất lặng lẽ, log thì đầy lỗi. Tắt là gỡ hẳn webhook, bật lại thì đăng ký lại.
     */
    @Override
    public void beforeToggleSave(ChannelOperation op) {
        TenantChannel channel = op.getChannel();
        if (!telegramService.isConfigured(channel)) {
            return;
        }
        if (op.isNextActive()) {
            telegramService.registerWebhook(channel);
        } else {
            telegramService.unregisterWebhook(channel);
        }
    }

    /**
     * Kênh chỉ bị xoá mềm, nhưng webhook phải gỡ ngay: để nguyên thì Telegram vẫn đẩy tin
     * về một kênh đã ngừng phục vụ trong suốt 30 ngày chờ purge.
     */
    @Override
    public void beforeDeleteSave(ChannelOperation op) {
        TenantChannel channel = op.getChannel();
        if (!telegramService.unregisterWebhook(channel)) {
            enqueueWebhookCleanup(channel.getId(), telegramService.botTokenOf(channel),
                    configString(channel.getConfig(), TelegramService.CONFIG_BOT_USERNAME));
        }
    }

    // ---------------------------------------------------------------- helper

    private void assertBotTokenNotUsedElsewhere(String botToken, String currentChannelId) {
        String fingerprint = secretCipher.fingerprint(botToken);
        if (fingerprint == null) {
            return;
        }
        tenantChannelRepository.findFirstByIdentityFingerprint(ChannelType.TELEGRAM.name(), fingerprint)
                .filter(other -> currentChannelId == null || !currentChannelId.equals(other.getId()))
                .ifPresent(other -> {
                    log.warn("Từ chối dùng lại bot token: token này đã gắn cho channelId={} của tenant {}",
                            other.getId(), other.getTenantId());
                    throw duplicateIdentityException();
                });
    }

    private void retireBotWebhook(String channelId, String botToken, String botUsername) {
        if (botToken == null || botToken.isBlank()) {
            return;
        }
        if (!telegramService.unregisterWebhookByToken(botToken, channelId)) {
            enqueueWebhookCleanup(channelId, botToken, botUsername);
        }
    }

    private void enqueueWebhookCleanup(String channelId, String botToken, String botUsername) {
        if (botToken == null || botToken.isBlank()) {
            log.error("CHƯA gỡ được webhook của bot từng gắn với channelId={} và cũng không "
                    + "còn token để thử lại. Cần gỡ thủ công bằng BotFather.", channelId);
            return;
        }
        try {
            cleanupTaskRepository.save(ChannelCleanupTask.builder()
                    .channelType(ChannelType.TELEGRAM)
                    .previousChannelId(channelId)
                    .credential(botToken)
                    .label(botUsername)
                    .createdAt(Instant.now())
                    .attempts(1)
                    .lastError("Gỡ webhook thất bại")
                    .resolved(false)
                    .build());
            log.warn("Chưa gỡ được webhook của bot @{} (từng gắn với channelId={}). "
                    + "Đã ghi vào danh sách cần gỡ, job định kỳ sẽ thử lại.", botUsername, channelId);
        } catch (Exception ex) {
            log.error("CHƯA gỡ được webhook của bot @{} (từng gắn với channelId={}) và cũng không "
                    + "ghi được việc cần gỡ: {}. Cần gỡ thủ công bằng BotFather.",
                    botUsername, channelId, ex.getMessage());
        }
    }

    private static String configString(Map<String, Object> config, String key) {
        Object value = config != null ? config.get(key) : null;
        return value != null ? String.valueOf(value) : null;
    }
}
