package iuh.fit.channelservice.lifecycle;

import iuh.fit.channelservice.model.ChannelCleanupTask;
import iuh.fit.channelservice.model.ChannelType;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.ChannelCleanupTaskRepository;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.service.ZaloBotService;
import iuh.fit.channelservice.util.SecretCipher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;

@Component
@RequiredArgsConstructor
@Slf4j
public class ZaloBotChannelHandler implements ChannelLifecycleHandler {

    private static final String WEBHOOK_REGISTERED = "zaloBot.webhookRegistered";
    private static final String BOT_CHANGED = "zaloBot.botChanged";

    private final TenantChannelRepository tenantChannelRepository;
    private final ZaloBotService zaloBotService;
    private final SecretCipher secretCipher;
    private final ChannelCleanupTaskRepository cleanupTaskRepository;

    @Override
    public ChannelType type() {
        return ChannelType.ZALO_BOT;
    }

    @Override
    public void validateAndNormalize(ChannelOperation op) {
        if (op.isCreate()) {
            String botToken = configString(op.getConfig(), ZaloBotService.CONFIG_BOT_TOKEN);
            if (botToken == null || botToken.isBlank()) {
                throw new IllegalArgumentException("Cần nhập token của bot Zalo.");
            }
            assertBotTokenNotUsedElsewhere(botToken, null);
        }
    }

    @Override
    public String identityFingerprint(Map<String, Object> config) {
        return secretCipher.fingerprint(configString(config, ZaloBotService.CONFIG_BOT_TOKEN));
    }

    @Override
    public IllegalArgumentException duplicateIdentityException() {
        return new IllegalArgumentException("Bot Zalo này đã được kết nối ở một kênh khác. "
                + "Mỗi bot chỉ dùng được cho một kênh, vì Zalo chỉ giữ một webhook cho mỗi bot.");
    }

    @Override
    public void afterCreated(ChannelOperation op) {
        zaloBotService.ensureWebhookSecret(op.getChannel());
        op.setChannel(tenantChannelRepository.save(op.getChannel()));
        zaloBotService.registerWebhook(op.getChannel());
        op.flag(WEBHOOK_REGISTERED);
        op.requestResave();
    }

    @Override
    public void compensateCreate(ChannelOperation op) {
        if (op.isFlagged(WEBHOOK_REGISTERED)) {
            zaloBotService.unregisterWebhook(op.getChannel());
        }
    }

    @Override
    public void beforeUpdateSave(ChannelOperation op) {
        TenantChannel channel = op.getChannel();
        String previousBotToken = configString(op.getPreviousConfig(), ZaloBotService.CONFIG_BOT_TOKEN);
        String newBotToken = configString(channel.getConfig(), ZaloBotService.CONFIG_BOT_TOKEN);

        boolean botChanged = false;
        if (newBotToken != null && !newBotToken.isBlank() && !newBotToken.equals(previousBotToken)) {
            assertBotTokenNotUsedElsewhere(newBotToken, channel.getId());
            botChanged = true;
            op.flag(BOT_CHANGED);
        }

        if (botChanged || (op.activeChanged() && zaloBotService.isConfigured(channel))) {
            if (op.isNextActive()) {
                zaloBotService.registerWebhook(channel);
                op.flag(WEBHOOK_REGISTERED);
            } else if (!botChanged) {
                zaloBotService.unregisterWebhook(channel);
            }
        }
    }

    @Override
    public void onUpdateSaveFailed(ChannelOperation op) {
        if (op.isFlagged(WEBHOOK_REGISTERED)) {
            zaloBotService.unregisterWebhook(op.getChannel());
        }
    }

    @Override
    public void afterUpdateSaved(ChannelOperation op) {
        if (op.isFlagged(BOT_CHANGED)) {
            retireBotWebhook(op.getChannel().getId(),
                    configString(op.getPreviousConfig(), ZaloBotService.CONFIG_BOT_TOKEN),
                    configString(op.getPreviousConfig(), ZaloBotService.CONFIG_BOT_NAME));
        }
    }

    @Override
    public void beforeToggleSave(ChannelOperation op) {
        TenantChannel channel = op.getChannel();
        if (!zaloBotService.isConfigured(channel)) {
            return;
        }
        if (op.isNextActive()) {
            zaloBotService.registerWebhook(channel);
        } else {
            zaloBotService.unregisterWebhook(channel);
        }
    }

    @Override
    public void beforeDeleteSave(ChannelOperation op) {
        TenantChannel channel = op.getChannel();
        if (!zaloBotService.unregisterWebhook(channel)) {
            enqueueWebhookCleanup(channel.getId(), zaloBotService.botTokenOf(channel),
                    configString(channel.getConfig(), ZaloBotService.CONFIG_BOT_NAME));
        }
    }

    private void assertBotTokenNotUsedElsewhere(String botToken, String currentChannelId) {
        String fingerprint = secretCipher.fingerprint(botToken);
        if (fingerprint == null) {
            return;
        }
        tenantChannelRepository.findFirstByIdentityFingerprint(ChannelType.ZALO_BOT.name(), fingerprint)
                .filter(other -> currentChannelId == null || !currentChannelId.equals(other.getId()))
                .ifPresent(other -> {
                    log.warn("Từ chối dùng lại token bot Zalo: token này đã gắn cho channelId={} của tenant {}",
                            other.getId(), other.getTenantId());
                    throw duplicateIdentityException();
                });
    }

    private void retireBotWebhook(String channelId, String botToken, String botName) {
        if (botToken == null || botToken.isBlank()) {
            return;
        }
        if (!zaloBotService.unregisterWebhookByToken(botToken, channelId)) {
            enqueueWebhookCleanup(channelId, botToken, botName);
        }
    }

    private void enqueueWebhookCleanup(String channelId, String botToken, String botName) {
        if (botToken == null || botToken.isBlank()) {
            log.error("Chưa gỡ được webhook của bot Zalo từng gắn với channelId={} và không còn token để thử lại.",
                    channelId);
            return;
        }
        try {
            cleanupTaskRepository.save(ChannelCleanupTask.builder()
                    .channelType(ChannelType.ZALO_BOT)
                    .previousChannelId(channelId)
                    .credential(botToken)
                    .label(botName)
                    .createdAt(Instant.now())
                    .attempts(1)
                    .lastError("Gỡ webhook thất bại")
                    .resolved(false)
                    .build());
            log.warn("Chưa gỡ được webhook của bot Zalo {} (channelId={}), đã ghi vào danh sách cần gỡ.",
                    botName, channelId);
        } catch (Exception ex) {
            log.error("Chưa gỡ được webhook của bot Zalo {} (channelId={}) và không ghi được việc cần gỡ: {}",
                    botName, channelId, ex.getMessage());
        }
    }

    private static String configString(Map<String, Object> config, String key) {
        Object value = config != null ? config.get(key) : null;
        return value != null ? String.valueOf(value) : null;
    }
}
